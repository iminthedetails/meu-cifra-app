#!/usr/bin/env python3
"""Extrai a melodia vocal de um áudio e exporta partitura para violino (.musicxml e .abc)."""

from __future__ import annotations

import argparse
import math
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import List, Optional, Tuple

import librosa
import numpy as np
from music21 import clef, instrument, key as m21_key, meter, note, stream, tempo
from scipy.signal import medfilt

# Perfis de Krumhansl-Schmuckler (C, C#, D, ..., B)
_MAJOR_PROFILE = np.array(
    [6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88],
    dtype=float,
)
_MINOR_PROFILE = np.array(
    [6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17],
    dtype=float,
)
_PITCH_CLASSES_SHARP = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
_PITCH_CLASSES_FLAT = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]

# Índices de pitch class que preferem bemol em tonalidades comuns
_FLAT_MAJOR_INDICES = {1, 3, 5, 8, 10}  # Db, Eb, F, Ab, Bb
_FLAT_MINOR_INDICES = {0, 2, 3, 5, 7, 10}  # Cm, Dm, Ebm, Fm, Gm, Bbm


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Extrai melodia vocal de áudio e converte em partitura para violino (.musicxml + .abc)."
    )
    parser.add_argument(
        "--audio-file",
        type=str,
        default=None,
        help="Caminho para áudio completo (.mp3/.wav/.m4a/.flac). Usa Demucs para separar vocais.",
    )
    parser.add_argument(
        "--vocals-file",
        type=str,
        default=None,
        help="Caminho direto para vocals.wav já separado (pula o Demucs).",
    )
    parser.add_argument(
        "--title",
        type=str,
        default=None,
        help="Título da partitura (padrão: nome do arquivo).",
    )
    parser.add_argument(
        "--key",
        type=str,
        default=None,
        help="Tonalidade opcional (ex: Cm, Ab). Se omitida, estima via Krumhansl-Schmuckler.",
    )
    parser.add_argument(
        "--start",
        type=float,
        default=0.0,
        help="Início do trecho em segundos (padrão: 0.0).",
    )
    parser.add_argument(
        "--end",
        type=float,
        default=None,
        help="Fim do trecho em segundos (padrão: None = até o final).",
    )
    parser.add_argument(
        "--demucs-model",
        type=str,
        default="htdemucs_6s",
        help="Modelo Demucs (padrão: htdemucs_6s).",
    )
    parser.add_argument(
        "--shifts",
        type=int,
        default=1,
        help="Número de shifts do Demucs (padrão: 1).",
    )
    parser.add_argument(
        "--grid",
        type=int,
        choices=[8, 16],
        default=8,
        help="Subdivisão mínima da quantização: 8 (colcheia) ou 16 (semicolcheia). Padrão: 8.",
    )
    parser.add_argument(
        "--output-dir",
        type=str,
        default="scripts/output",
        help="Diretório de saída (padrão: scripts/output).",
    )

    args = parser.parse_args()
    if not args.audio_file and not args.vocals_file:
        parser.error("Informe ao menos --audio-file ou --vocals-file.")
    if args.start < 0:
        parser.error("--start deve ser >= 0.")
    if args.end is not None and args.end <= args.start:
        parser.error("--end deve ser maior que --start.")
    return args


def sanitize_filename(name: str) -> str:
    cleaned = re.sub(r"[^a-zA-Z0-9_-]+", "_", name.strip())
    cleaned = cleaned.strip("_")
    return cleaned or "melodia"


def convert_to_wav_if_needed(audio_path: Path, tmp_dir: Path) -> Path:
    if audio_path.suffix.lower() == ".wav":
        return audio_path
    wav_path = tmp_dir / f"{audio_path.stem}_converted.wav"
    cmd = [
        "ffmpeg",
        "-y",
        "-i",
        str(audio_path),
        "-acodec",
        "pcm_s16le",
        "-ar",
        "44100",
        str(wav_path),
    ]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    return wav_path


def run_demucs(wav_path: Path, model: str, shifts: int, tmp_dir: Path) -> Path:
    out_dir = tmp_dir / "demucs_out"
    cmd = [
        sys.executable,
        "-m",
        "demucs",
        "-n",
        model,
        "--shifts",
        str(shifts),
        "--two-stems",
        "vocals",
        "-o",
        str(out_dir),
        str(wav_path),
    ]
    subprocess.run(cmd, check=True)
    vocals_path = out_dir / model / wav_path.stem / "vocals.wav"
    if not vocals_path.exists():
        candidates = list(out_dir.rglob("vocals.wav"))
        if not candidates:
            raise FileNotFoundError(f"vocals.wav não encontrado em {out_dir}")
        vocals_path = candidates[0]
    return vocals_path


def estimate_tempo_bpm(y: np.ndarray, sr: int) -> float:
    tempo_val, _ = librosa.beat.beat_track(y=y, sr=sr)
    bpm = float(np.atleast_1d(tempo_val)[0])
    if not math.isfinite(bpm) or bpm <= 0.0:
        return 100.0
    return bpm


def estimate_key_krumhansl(y: np.ndarray, sr: int) -> str:
    chroma = librosa.feature.chroma_cens(y=y, sr=sr)
    chroma_mean = np.mean(chroma, axis=1)
    if np.allclose(chroma_mean, 0):
        return "C"

    best_score = -np.inf
    best_key = "C"

    for i in range(12):
        maj_rot = np.roll(_MAJOR_PROFILE, i)
        maj_corr = float(np.corrcoef(chroma_mean, maj_rot)[0, 1])
        if math.isfinite(maj_corr) and maj_corr > best_score:
            best_score = maj_corr
            name = _PITCH_CLASSES_FLAT[i] if i in _FLAT_MAJOR_INDICES else _PITCH_CLASSES_SHARP[i]
            best_key = name

        min_rot = np.roll(_MINOR_PROFILE, i)
        min_corr = float(np.corrcoef(chroma_mean, min_rot)[0, 1])
        if math.isfinite(min_corr) and min_corr > best_score:
            best_score = min_corr
            name = _PITCH_CLASSES_FLAT[i] if i in _FLAT_MINOR_INDICES else _PITCH_CLASSES_SHARP[i]
            best_key = f"{name}m"

    return best_key


def extract_midi_events(
    y_vocals: np.ndarray,
    sr: int,
    hop_length: int = 512,
    frame_length: int = 2048,
) -> List[Tuple[int, float, float]]:
    f0, voiced_flag, voiced_probs = librosa.pyin(
        y_vocals,
        fmin=librosa.note_to_hz("C2"),
        fmax=librosa.note_to_hz("C6"),
        sr=sr,
        frame_length=frame_length,
        hop_length=hop_length,
    )

    valid = voiced_flag & (voiced_probs > 0.5) & (~np.isnan(f0))
    midi_frames: List[Optional[int]] = [None] * len(f0)
    if np.any(valid):
        midi_vals = np.round(librosa.hz_to_midi(f0[valid])).astype(int)
        valid_indices = np.where(valid)[0]
        for idx, m_val in zip(valid_indices, midi_vals):
            midi_frames[idx] = int(m_val)

    # Filtro de mediana (kernel 5) apenas sobre segmentos vozeados contínuos
    filtered_frames: List[Optional[int]] = list(midi_frames)
    n = len(midi_frames)
    i = 0
    while i < n:
        if midi_frames[i] is None:
            i += 1
            continue
        j = i
        while j < n and midi_frames[j] is not None:
            j += 1
        segment = np.array(midi_frames[i:j], dtype=int)
        if len(segment) >= 5:
            smoothed = medfilt(segment, kernel_size=5).astype(int)
            for k, val in enumerate(smoothed):
                filtered_frames[i + k] = int(val)
        i = j

    # Agrupar frames consecutivos com o mesmo MIDI em eventos (midi, start_sec, end_sec)
    frame_dur = hop_length / float(sr)
    events: List[Tuple[int, float, float]] = []
    curr_midi: Optional[int] = None
    curr_start = 0

    for idx, m_val in enumerate(filtered_frames):
        if m_val != curr_midi:
            if curr_midi is not None:
                events.append((curr_midi, curr_start * frame_dur, idx * frame_dur))
            curr_midi = m_val
            curr_start = idx

    if curr_midi is not None:
        events.append((curr_midi, curr_start * frame_dur, len(filtered_frames) * frame_dur))

    # Descartar eventos com duração < 0.08 s (80 ms)
    events = [ev for ev in events if (ev[2] - ev[1]) >= 0.08]

    # Fundir eventos adjacentes com mesmo MIDI separados por pausa < 0.05 s
    merged: List[Tuple[int, float, float]] = []
    for ev in events:
        if merged and merged[-1][0] == ev[0] and (ev[1] - merged[-1][2]) < 0.05:
            prev_midi, prev_start, _ = merged[-1]
            merged[-1] = (prev_midi, prev_start, ev[2])
        else:
            merged.append(ev)

    return merged


def adapt_for_violin(events: List[Tuple[int, float, float]]) -> Tuple[List[Tuple[int, float, float]], int]:
    if not events:
        return [], 0

    midis = [ev[0] for ev in events]
    octaves_shifted = 0

    while True:
        below_g3 = sum(1 for m in midis if m < 55)
        pct_below = below_g3 / len(midis)
        max_midi = max(midis)
        if pct_below > 0.15 and (max_midi + 12) <= 96:
            midis = [m + 12 for m in midis]
            octaves_shifted += 1
        else:
            break

    print(f"Ajuste de oitava para violino: +{octaves_shifted} oitava(s) ({octaves_shifted * 12} semitons).")

    adapted: List[Tuple[int, float, float]] = []
    for (orig_m, start_s, end_s), m in zip(events, midis):
        while m < 55:
            m += 12
        while m > 96:
            m -= 12
        # Garantia final dentro da extensão G3 (55) .. E7 (100)
        if m < 55:
            m = 55
        elif m > 100:
            m = 100
        adapted.append((m, start_s, end_s))

    return adapted, octaves_shifted


def quantize_to_grid(
    events: List[Tuple[int, float, float]],
    bpm: float,
    grid: int,
) -> List[Tuple[Optional[int], int]]:
    """Retorna lista de (midi_ou_None, duracao_em_unidades_da_grade)."""
    if not events:
        return []

    unit_sec = (60.0 / bpm) / (grid / 4.0)
    quantized: List[Tuple[Optional[int], int]] = []
    cursor_unit = 0

    for m_val, start_s, end_s in events:
        start_u = max(cursor_unit, int(round(start_s / unit_sec)))
        dur_u = max(1, int(round((end_s - start_s) / unit_sec)))

        if start_u > cursor_unit:
            quantized.append((None, start_u - cursor_unit))

        quantized.append((m_val, dur_u))
        cursor_unit = start_u + dur_u

    return quantized


def export_musicxml(
    quantized: List[Tuple[Optional[int], int]],
    title: str,
    key_str: str,
    bpm: float,
    grid: int,
    out_path: Path,
) -> None:
    score = stream.Score()
    part = stream.Part()
    part.insert(0, instrument.Violin())
    part.insert(0, clef.TrebleClef())
    part.insert(0, meter.TimeSignature("4/4"))
    part.insert(0, tempo.MetronomeMark(number=round(bpm)))

    try:
        if key_str.endswith("m") and len(key_str) > 1:
            part.insert(0, m21_key.Key(key_str[:-1], "minor"))
        else:
            part.insert(0, m21_key.Key(key_str, "major"))
    except Exception:
        part.insert(0, m21_key.Key("C"))

    unit_ql = 4.0 / float(grid)
    for m_val, dur_u in quantized:
        ql = dur_u * unit_ql
        if m_val is None:
            el = note.Rest(quarterLength=ql)
        else:
            el = note.Note(m_val, quarterLength=ql)
        part.append(el)

    part.makeMeasures(inPlace=True)
    score.insert(0, part)
    score.metadata = score.metadata or stream.metadata.Metadata()
    score.metadata.title = title
    score.write("musicxml", fp=str(out_path))


def midi_to_abc_pitch(midi_num: int) -> str:
    pitch_names = ["C", "^C", "D", "^D", "E", "F", "^F", "G", "^G", "A", "^A", "B"]
    pc = midi_num % 12
    octave = (midi_num // 12) - 1  # MIDI 60 = C4
    base = pitch_names[pc]

    if octave <= 4:
        # C4 -> C, C3 -> C,
        commas = "," * (4 - octave)
        return f"{base}{commas}"
    else:
        # C5 -> c, C6 -> c', C7 -> c''
        apostrophes = "'" * (octave - 5)
        return f"{base.lower()}{apostrophes}"


def export_abc(
    quantized: List[Tuple[Optional[int], int]],
    title: str,
    key_str: str,
    bpm: float,
    grid: int,
    out_path: Path,
) -> None:
    units_per_measure = grid  # Em 4/4 com L:1/8 -> 8 unidades; L:1/16 -> 16 unidades
    lines = [
        "X:1",
        f"T:{title}",
        "M:4/4",
        f"L:1/{grid}",
        f"Q:1/4={round(bpm)}",
        f"K:{key_str}",
    ]

    measures: List[str] = []
    current_tokens: List[str] = []
    current_units = 0

    for m_val, dur_u in quantized:
        remaining = dur_u
        while remaining > 0:
            space = units_per_measure - current_units
            take = min(remaining, space)
            symbol = "z" if m_val is None else midi_to_abc_pitch(m_val)
            token = symbol if take == 1 else f"{symbol}{take}"
            current_tokens.append(token)
            current_units += take
            remaining -= take

            if current_units == units_per_measure:
                measures.append(" ".join(current_tokens))
                current_tokens = []
                current_units = 0

    if current_tokens:
        measures.append(" ".join(current_tokens))

    # Agrupa 4 compassos por linha para legibilidade
    body_lines: List[str] = []
    for i in range(0, len(measures), 4):
        chunk = " | ".join(measures[i : i + 4]) + " |"
        body_lines.append(chunk)

    if body_lines:
        body_lines[-1] = body_lines[-1][:-1] + "|]"

    out_path.write_text("\n".join(lines + body_lines) + "\n", encoding="utf-8")


def main() -> None:
    args = parse_args()

    source_path = Path(args.vocals_file or args.audio_file).expanduser().resolve()
    if not source_path.exists():
        raise FileNotFoundError(f"Arquivo não encontrado: {source_path}")

    title = args.title or source_path.stem
    safe_id = sanitize_filename(title)
    output_dir = Path(args.output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)

    tmp_dir = Path(tempfile.mkdtemp(prefix="extract_melody_"))
    try:
        if args.audio_file:
            audio_path = Path(args.audio_file).expanduser().resolve()
            wav_path = convert_to_wav_if_needed(audio_path, tmp_dir)
            y_full, sr_full = librosa.load(str(wav_path), sr=None, mono=True)
            bpm = estimate_tempo_bpm(y_full, sr_full)
            vocals_path = run_demucs(wav_path, args.demucs_model, args.shifts, tmp_dir)
            y_vocals, sr = librosa.load(str(vocals_path), sr=None, mono=True)
        else:
            vocals_path = Path(args.vocals_file).expanduser().resolve()
            y_vocals, sr = librosa.load(str(vocals_path), sr=None, mono=True)
            bpm = estimate_tempo_bpm(y_vocals, sr)

        # Recorte --start / --end
        start_sample = int(args.start * sr)
        end_sample = int(args.end * sr) if args.end is not None else len(y_vocals)
        y_vocals_slice = y_vocals[start_sample:end_sample]

        if len(y_vocals_slice) == 0:
            raise ValueError("Trecho de áudio vazio após aplicar --start / --end.")

        detected_key = args.key or estimate_key_krumhansl(y_vocals_slice, sr)
        events = extract_midi_events(y_vocals_slice, sr)
        adapted_events, octaves_shifted = adapt_for_violin(events)
        quantized = quantize_to_grid(adapted_events, bpm, args.grid)

        musicxml_path = output_dir / f"melodia_{safe_id}.musicxml"
        abc_path = output_dir / f"melodia_{safe_id}.abc"

        export_musicxml(quantized, title, detected_key, bpm, args.grid, musicxml_path)
        export_abc(quantized, title, detected_key, bpm, args.grid, abc_path)

        total_notes = sum(1 for m_val, _ in quantized if m_val is not None)
        print("\n=== Resumo da Extração ===")
        print(f"Título: {title}")
        print(f"BPM: {bpm:.1f}")
        print(f"Tonalidade: {detected_key}")
        print(f"Ajuste de oitava: +{octaves_shifted}")
        print(f"Total de notas: {total_notes}")
        print(f"MusicXML: {musicxml_path}")
        print(f"ABC: {abc_path}")
    finally:
        shutil.rmtree(tmp_dir, ignore_errors=True)


if __name__ == "__main__":
    main()
