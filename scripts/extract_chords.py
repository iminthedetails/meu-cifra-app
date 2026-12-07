import argparse
import json
import re
import shutil
import subprocess
import sys
from pathlib import Path
import numpy as np
import requests
import yt_dlp
import librosa


NOTAS = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B']


def criar_templates_acordes(extended: bool = False):
    """Cria templates das 24 tríades essenciais (ou inclui 7/m7/7M com penalidade se extended=True)."""
    qualidades = {
        '':  ([(0, 1.0), (4, 1.0), (7, 1.0)], 1.00),
        'm': ([(0, 1.0), (3, 1.0), (7, 1.0)], 1.00),
    }

    if extended:
        qualidades.update({
            '7':  ([(0, 1.0), (4, 1.0), (7, 0.9), (10, 0.8)], 0.94),
            '7M': ([(0, 1.0), (4, 1.0), (7, 0.9), (11, 0.8)], 0.94),
            'm7': ([(0, 1.0), (3, 1.0), (7, 0.9), (10, 0.8)], 0.94),
        })

    labels = []
    templates = []
    penalties = []
    for i, nota in enumerate(NOTAS):
        for sufixo, (intervalos_pesos, penalidade) in qualidades.items():
            vetor = np.zeros(12)
            for interv, peso in intervalos_pesos:
                vetor[(i + interv) % 12] = peso
            vetor /= np.linalg.norm(vetor)
            labels.append(f"{nota}{sufixo}")
            templates.append(vetor)
            penalties.append(penalidade)

    return labels, np.array(templates), np.array(penalties)[:, None]


def estimar_tom_krumhansl(chroma: np.ndarray) -> str:
    """Estima o tom global via perfis de Krumhansl-Schmuckler (Maior e Menor)."""
    perfil_maior = np.array([6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88])
    perfil_menor = np.array([6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17])

    chroma_medio = np.mean(chroma, axis=1)
    if np.allclose(chroma_medio, 0):
        return "C"

    melhor_corr = -float("inf")
    melhor_tom = "C"

    for root in range(12):
        rot_maior = np.roll(perfil_maior, root)
        corr_maior = float(np.corrcoef(chroma_medio, rot_maior)[0, 1])
        if corr_maior > melhor_corr:
            melhor_corr = corr_maior
            melhor_tom = NOTAS[root]

        rot_menor = np.roll(perfil_menor, root)
        corr_menor = float(np.corrcoef(chroma_medio, rot_menor)[0, 1])
        if corr_menor > melhor_corr:
            melhor_corr = corr_menor
            melhor_tom = f"{NOTAS[root]}m"

    return melhor_tom


def buscar_letra_lrclib(title: str, artist: str, duration_sec: int) -> list[tuple[int, str]] | None:
    """Busca letra sincronizada no LRCLIB e retorna lista de (start_ms, texto) ou None."""
    try:
        resp = requests.get(
            "https://lrclib.net/api/search",
            params={"q": f"{artist} {title}".strip()},
            timeout=8,
        )
        resp.raise_for_status()
        items = resp.json()
        if not isinstance(items, list):
            return None

        lrc_pattern = re.compile(r"^\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]\s*(.*)$")
        for item in items:
            synced = item.get("syncedLyrics")
            if not synced or not isinstance(synced, str):
                continue

            parsed: list[tuple[int, str]] = []
            for raw_line in synced.splitlines():
                match = lrc_pattern.match(raw_line.strip())
                if not match:
                    continue
                minutes = int(match.group(1))
                seconds = int(match.group(2))
                frac = match.group(3) or "0"
                millis = int(frac.ljust(3, "0")[:3])
                text = match.group(4).strip()
                if text:
                    start_ms = (minutes * 60 + seconds) * 1000 + millis
                    parsed.append((start_ms, text))

            if parsed:
                parsed.sort(key=lambda x: x[0])
                return parsed
    except Exception:
        print("    LRCLIB indisponível/offline, seguindo sem letra sincronizada.")
        return None
    return None


def transcrever_whisper(wav_path: Path, lang: str) -> list[dict]:
    """Transcreve áudio com faster-whisper (lazy import) retornando segmentos com palavras e timestamps."""
    from faster_whisper import WhisperModel

    model = WhisperModel("small", device="cpu", compute_type="int8")
    segments_iter, _ = model.transcribe(
        str(wav_path),
        language=lang,
        vad_filter=True,
        word_timestamps=True,
    )

    segments: list[dict] = []
    for seg in segments_iter:
        words: list[tuple[int, str]] = []
        if seg.words:
            for w in seg.words:
                word_text = (w.word or "").strip()
                if word_text:
                    words.append((int(round(w.start * 1000)), word_text))
        if words:
            segments.append({"words": words})
    return segments


def _encontrar_limite_palavra(text: str, target_idx: int) -> int:
    """Encontra o índice de limite de palavra mais próximo em `text` para evitar quebrar palavras."""
    if target_idx <= 0:
        return 0
    if target_idx >= len(text):
        return len(text)
    if text[target_idx] == " " or text[target_idx - 1] == " ":
        return target_idx

    left = target_idx
    while left > 0 and text[left - 1] != " ":
        left -= 1

    right = target_idx
    while right < len(text) and text[right] != " ":
        right += 1

    if target_idx - left <= right - target_idx:
        return left
    return right


def gerar_chordpro_de_lrc(lrc_lines: list[tuple[int, str]], chords_list: list[dict]) -> list[str]:
    """Gera linhas no formato ChordPro combinando versos LRC com acordes por proporção temporal."""
    if not lrc_lines:
        return []

    result: list[str] = []
    for i, (line_start, text) in enumerate(lrc_lines):
        next_line_start = lrc_lines[i + 1][0] if i + 1 < len(lrc_lines) else float("inf")
        line_chords = [
            c for c in chords_list
            if line_start <= c["startMs"] < next_line_start
        ]

        if not line_chords:
            result.append(text)
            continue

        span = (next_line_start - line_start) if next_line_start != float("inf") else max(
            (line_chords[-1]["endMs"] - line_start), 1
        )
        span = max(span, 1)

        insertions: list[tuple[int, str]] = []
        for chord in line_chords:
            ratio = max(0.0, min(1.0, (chord["startMs"] - line_start) / span))
            raw_idx = int(round(ratio * len(text)))
            word_idx = _encontrar_limite_palavra(text, raw_idx)
            insertions.append((word_idx, f"[{chord['label']}]"))

        line_out = text
        for idx, tag in sorted(insertions, key=lambda x: x[0], reverse=True):
            line_out = line_out[:idx] + tag + line_out[idx:]

        result.append(line_out)

    return result


def gerar_chordpro_de_whisper(segments: list[dict], chords_list: list[dict]) -> list[str]:
    """Gera linhas no formato ChordPro usando timestamps de palavras do Whisper."""
    if not segments:
        return []

    chord_idx = 0
    num_chords = len(chords_list)
    prev_word_ms = -1
    lines: list[str] = []

    for seg in segments:
        tokens: list[str] = []
        for word_ms, word_text in seg.get("words", []):
            prefix_chords: list[str] = []
            while chord_idx < num_chords and chords_list[chord_idx]["startMs"] <= word_ms:
                if chords_list[chord_idx]["startMs"] > prev_word_ms:
                    prefix_chords.append(f"[{chords_list[chord_idx]['label']}]")
                chord_idx += 1

            tokens.append("".join(prefix_chords) + word_text)
            prev_word_ms = word_ms

        if tokens:
            lines.append(" ".join(tokens))

    return lines


def separar_stems_demucs(wav_path: Path, stems_dir: Path, model: str, shifts: int) -> Path:
    """Separa faixas de áudio usando Demucs e retorna o diretório das faixas geradas."""
    subprocess.run(
        [
            sys.executable,
            "-m",
            "demucs",
            "-n",
            model,
            "--shifts",
            str(shifts),
            "-o",
            str(stems_dir),
            str(wav_path),
        ],
        check=True,
    )
    return stems_dir / model / wav_path.stem


def gerar_cifra_json(
    youtube_url: str | None,
    output_dir: Path,
    inertia: float = 0.65,
    temperature: float = 10.0,
    min_ms: int = 250,
    no_whisper: bool = False,
    lang: str = "pt",
    extended: bool = False,
    tuning: float | None = None,
    use_demucs: bool = False,
    demucs_model: str = "htdemucs_6s",
    shifts: int = 1,
    audio_file: str | None = None,
    title_override: str | None = None,
    artist_override: str | None = None,
    youtube_id_override: str | None = None,
) -> Path:
    output_dir.mkdir(parents=True, exist_ok=True)
    temp_base = output_dir / "temp_audio"
    wav_path = output_dir / "temp_audio.wav"
    stems_dir = output_dir / "temp_stems"
    delete_wav_on_cleanup = False

    ydl_opts = {
        'format': 'bestaudio/best',
        'outtmpl': f'{temp_base}.%(ext)s',
        'postprocessors': [{
            'key': 'FFmpegExtractAudio',
            'preferredcodec': 'wav',
        }],
        'quiet': True,
        'no_warnings': True,
    }

    try:
        if audio_file is not None:
            src_path = Path(audio_file)
            if not src_path.is_file():
                raise FileNotFoundError(f"Arquivo de áudio não encontrado: {audio_file}")

            print(f"1/5 Preparando áudio local ({src_path.name})...")
            if src_path.suffix.lower() == ".wav":
                wav_path = src_path
                delete_wav_on_cleanup = False
            else:
                subprocess.run(
                    ["ffmpeg", "-y", "-i", str(src_path), "-ar", "44100", "-ac", "2", str(wav_path)],
                    check=True,
                )
                delete_wav_on_cleanup = True

            yt_id = youtube_id_override
            title = title_override or src_path.stem
            artist = artist_override or ""
            duration_sec = 0
            raw_id = yt_id or src_path.stem
            safe_id = re.sub(r"[^A-Za-z0-9_-]", "_", raw_id).strip("_") or "local_audio"
        else:
            print("1/5 Baixando áudio e metadados do YouTube...")
            with yt_dlp.YoutubeDL(ydl_opts) as ydl:
                info = ydl.extract_info(youtube_url, download=True)
                yt_id = info.get('id', 'desconhecido')
                title = title_override or info.get('title', 'Sem Título')
                artist = artist_override or info.get('artist') or info.get('uploader', 'Desconhecido')
                duration_sec = info.get('duration', 0)
            delete_wav_on_cleanup = True
            safe_id = re.sub(r"[^A-Za-z0-9_-]", "_", yt_id).strip("_") or "desconhecido"

        print("2/5 Carregando áudio e estimando batidas/BPM...")
        y, sr = librosa.load(str(wav_path), sr=22050)
        hop_length = 2048
        tempo, beat_frames = librosa.beat.beat_track(y=y, sr=sr, hop_length=hop_length)
        bpm = int(round(float(tempo[0]) if hasattr(tempo, '__len__') else float(tempo)))

        print("3/5 Extraindo acordes (Beat-Sync CENS + CQT Baixo + Viterbi)...")
        if use_demucs:
            print(f"    Separando faixas com Demucs (modelo={demucs_model}, shifts={shifts})...")
            stem_out = separar_stems_demucs(wav_path, stems_dir, demucs_model, shifts)

            bass_path = stem_out / "bass.wav"
            y_bass, _ = librosa.load(str(bass_path), sr=sr)

            harmony_tracks = []
            for stem_name in ("guitar.wav", "piano.wav", "other.wav"):
                stem_path = stem_out / stem_name
                if stem_path.exists():
                    y_stem, _ = librosa.load(str(stem_path), sr=sr)
                    harmony_tracks.append(y_stem)

            if harmony_tracks:
                min_len = min(len(track) for track in harmony_tracks)
                y_harmony = np.sum([track[:min_len] for track in harmony_tracks], axis=0)
            else:
                y_harmony = librosa.effects.harmonic(y, margin=3.0)

            if tuning is None:
                tuning = float(librosa.estimate_tuning(y=y_harmony, sr=sr))
                print(f"    Afinação estimada: {tuning:+.2f} semitons")
            else:
                print(f"    Afinação forçada: {tuning:+.2f} semitons")

            chroma_cens = librosa.feature.chroma_cens(y=y_harmony, sr=sr, hop_length=hop_length, tuning=tuning)
            chroma_bass = librosa.feature.chroma_cqt(
                y=y_bass,
                sr=sr,
                hop_length=hop_length,
                fmin=librosa.note_to_hz('C2'),
                n_octaves=2,
                tuning=tuning,
            )
            min_frames = min(chroma_cens.shape[1], chroma_bass.shape[1])
            chroma_cens = chroma_cens[:, :min_frames]
            chroma_bass = chroma_bass[:, :min_frames]
            bass_norms = np.linalg.norm(chroma_bass, axis=0, keepdims=True)
            chroma_bass = np.divide(chroma_bass, bass_norms, out=np.zeros_like(chroma_bass), where=bass_norms != 0)
            chroma = 0.55 * chroma_cens + 0.45 * chroma_bass
        else:
            y_harm = librosa.effects.harmonic(y, margin=3.0)
            if tuning is None:
                tuning = float(librosa.estimate_tuning(y=y_harm, sr=sr))
                print(f"    Afinação estimada: {tuning:+.2f} semitons")
            else:
                print(f"    Afinação forçada: {tuning:+.2f} semitons")

            chroma_cens = librosa.feature.chroma_cens(y=y_harm, sr=sr, hop_length=hop_length, tuning=tuning)
            chroma_bass = librosa.feature.chroma_cqt(
                y=y_harm,
                sr=sr,
                hop_length=hop_length,
                fmin=librosa.note_to_hz('C2'),
                n_octaves=2,
                tuning=tuning,
            )
            bass_norms = np.linalg.norm(chroma_bass, axis=0, keepdims=True)
            chroma_bass = np.divide(chroma_bass, bass_norms, out=np.zeros_like(chroma_bass), where=bass_norms != 0)

            chroma = 0.55 * chroma_cens + 0.45 * chroma_bass

        chroma_mean = np.mean(chroma, axis=1)
        top5_idx = np.argsort(chroma_mean)[::-1][:5]
        top5_str = ", ".join(f"{NOTAS[i]} ({chroma_mean[i]:.2f})" for i in top5_idx)
        print(f"    Top 5 notas mais fortes: {top5_str}")

        original_key = estimar_tom_krumhansl(chroma)
        print(f"    Tom global estimado: {original_key}")

        beat_frames = librosa.util.fix_frames(beat_frames, x_min=0, x_max=chroma.shape[1])
        chroma_sync = librosa.util.sync(chroma, beat_frames, aggregate=np.median)

        chroma_centered = np.maximum(chroma_sync - np.mean(chroma_sync, axis=0, keepdims=True), 0.0)
        sync_norms = np.linalg.norm(chroma_centered, axis=0, keepdims=True)
        chroma_norm = np.divide(chroma_centered, sync_norms, out=np.zeros_like(chroma_centered), where=sync_norms != 0)

        labels, templates, penalties = criar_templates_acordes(extended=extended)
        similaridade = (templates @ chroma_norm) * penalties

        exp_sim = np.exp((similaridade - np.max(similaridade, axis=0)) * temperature)
        probabilidades = exp_sim / np.sum(exp_sim, axis=0, keepdims=True)

        matriz_transicao = librosa.sequence.transition_loop(len(labels), inertia)
        estados = librosa.sequence.viterbi_discriminative(probabilidades, matriz_transicao)

        beat_times = librosa.frames_to_time(beat_frames, sr=sr, hop_length=hop_length)
        total_duration_ms = int(duration_sec * 1000) if duration_sec else int((len(y) / sr) * 1000)

        chords_list = []
        if len(estados) > 0:
            acorde_atual = labels[estados[0]]
            inicio_ms = int(beat_times[0] * 1000) if len(beat_times) > 0 else 0

            for idx in range(1, len(estados)):
                novo_acorde = labels[estados[idx]]
                if novo_acorde != acorde_atual:
                    fim_ms = int(beat_times[idx] * 1000) if idx < len(beat_times) else total_duration_ms
                    if fim_ms - inicio_ms >= min_ms:
                        chords_list.append({
                            "startMs": inicio_ms,
                            "endMs": fim_ms,
                            "label": acorde_atual,
                        })
                    acorde_atual = novo_acorde
                    inicio_ms = fim_ms

            chords_list.append({
                "startMs": inicio_ms,
                "endMs": total_duration_ms,
                "label": acorde_atual,
            })

        print("4/5 Extraindo letra (LRCLIB -> fallback Whisper)...")
        chordpro_lines: list[str] = []
        lrc_lines = buscar_letra_lrclib(title, artist, duration_sec)
        if lrc_lines:
            print("    Letra encontrada no LRCLIB.")
            chordpro_lines = gerar_chordpro_de_lrc(lrc_lines, chords_list)
        elif not no_whisper:
            print(f"    LRCLIB sem resultados. Transcrevendo com faster-whisper (lang={lang})...")
            segments = transcrever_whisper(wav_path, lang)
            chordpro_lines = gerar_chordpro_de_whisper(segments, chords_list)
        else:
            print("    LRCLIB sem resultados e --no-whisper ativado. Seguindo sem letra.")

        print("5/5 Montando JSON compatível com SongChart...")
        song_chart = {
            "id": f"yt_{safe_id}" if yt_id else safe_id,
            "title": title,
            "artist": artist,
            "bpm": bpm,
            "originalKey": original_key,
            "youtubeId": yt_id,
            "chords": chords_list,
            "chordProLines": chordpro_lines,
        }

        output_file = output_dir / f"cifra_{safe_id}.json"
        with open(output_file, "w", encoding="utf-8") as f:
            json.dump(song_chart, f, ensure_ascii=False, indent=2)

        print(f"Pronto! {len(chords_list)} acordes e {len(chordpro_lines)} linhas ChordPro salvos em: {output_file}")
        return output_file
    finally:
        if delete_wav_on_cleanup and wav_path.exists():
            wav_path.unlink()
        if stems_dir.exists():
            shutil.rmtree(stems_dir, ignore_errors=True)


def main():
    parser = argparse.ArgumentParser(description="Extrai cifras e letras de um vídeo do YouTube ou áudio local para JSON.")
    parser.add_argument("url", nargs="?", default=None, help="URL completa do vídeo no YouTube")
    parser.add_argument("--audio-file", type=str, default=None, help="Caminho para arquivo de áudio local (.mp3, .wav, .m4a, .flac)")
    parser.add_argument("--title", default=None, help="Título da música (opcional, usado no modo local)")
    parser.add_argument("--artist", default=None, help="Artista da música (opcional, usado no modo local)")
    parser.add_argument("--youtube-id", default=None, help="ID do YouTube opcional para vincular ao player")
    parser.add_argument("--inertia", type=float, default=0.65, help="Inércia do Viterbi em beat-sync (padrão: 0.65)")
    parser.add_argument("--temp", type=float, default=10.0, help="Temperatura do Softmax")
    parser.add_argument("--min-ms", type=int, default=250, help="Duração mínima de um acorde em ms")
    parser.add_argument("--no-whisper", action="store_true", help="Pula o fallback do faster-whisper caso o LRCLIB não encontre a letra")
    parser.add_argument("--lang", default="pt", help="Idioma para transcrição no Whisper (padrão: pt)")
    parser.add_argument("--extended", action="store_true", help="Inclui sétimas ('7', 'm7', '7M') além das 24 tríades essenciais")
    parser.add_argument("--tuning", type=float, default=None, help="Desvio de afinação em semitons (padrão: estimado automaticamente)")
    parser.add_argument("--demucs", action="store_true", help="Ativa a separação de faixas via Demucs antes da extração de acordes")
    parser.add_argument("--demucs-model", default="htdemucs_6s", help="Modelo do Demucs a usar (padrão: htdemucs_6s)")
    parser.add_argument("--shifts", type=int, default=1, help="Número de shifts do Demucs (padrão: 1)")
    args = parser.parse_args()

    if not args.url and not args.audio_file:
        parser.error("Informe uma URL do YouTube ou --audio-file.")

    script_dir = Path(__file__).resolve().parent
    output_dir = script_dir / "output"
    gerar_cifra_json(
        args.url,
        output_dir,
        args.inertia,
        args.temp,
        args.min_ms,
        no_whisper=args.no_whisper,
        lang=args.lang,
        extended=args.extended,
        tuning=args.tuning,
        use_demucs=args.demucs,
        demucs_model=args.demucs_model,
        shifts=args.shifts,
        audio_file=args.audio_file,
        title_override=args.title,
        artist_override=args.artist,
        youtube_id_override=args.youtube_id,
    )


if __name__ == "__main__":
    main()
