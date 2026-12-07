import argparse
import json
import re
from pathlib import Path
import numpy as np
import requests
import yt_dlp
import librosa


def criar_templates_acordes():
    """Cria templates com pesos diferenciados para tríades, tétrades e tensões."""
    notas = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B']
    qualidades = {
        '':       [(0, 1.0), (4, 1.0), (7, 1.0)],
        'm':      [(0, 1.0), (3, 1.0), (7, 1.0)],
        'sus4':   [(0, 1.0), (5, 1.0), (7, 1.0)],
        'dim':    [(0, 1.0), (3, 1.0), (6, 1.0), (9, 0.8)],
        'm7(b5)': [(0, 1.0), (3, 1.0), (6, 1.0), (10, 0.8)],
        '7':      [(0, 1.0), (4, 1.0), (7, 0.9), (10, 0.8)],
        '7M':     [(0, 1.0), (4, 1.0), (7, 0.9), (11, 0.8)],
        'm7':     [(0, 1.0), (3, 1.0), (7, 0.9), (10, 0.8)],
        'add9':   [(0, 1.0), (4, 1.0), (7, 0.9), (2, 0.6)],
        '7M(9)':  [(0, 1.0), (4, 1.0), (7, 0.8), (11, 0.7), (2, 0.6)],
        'm7(9)':  [(0, 1.0), (3, 1.0), (7, 0.8), (10, 0.7), (2, 0.6)],
    }

    labels = []
    templates = []
    for i, nota in enumerate(notas):
        for sufixo, intervalos_pesos in qualidades.items():
            vetor = np.zeros(12)
            for interv, peso in intervalos_pesos:
                vetor[(i + interv) % 12] = peso
            vetor /= np.linalg.norm(vetor)
            labels.append(f"{nota}{sufixo}")
            templates.append(vetor)

    return labels, np.array(templates)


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

        # Insere da direita para a esquerda para preservar os índices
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


def gerar_cifra_json(
    youtube_url: str,
    output_dir: Path,
    inertia: float = 0.92,
    temperature: float = 10.0,
    min_ms: int = 250,
    no_whisper: bool = False,
    lang: str = "pt",
) -> Path:
    output_dir.mkdir(parents=True, exist_ok=True)
    temp_base = output_dir / "temp_audio"
    wav_path = output_dir / "temp_audio.wav"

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
        print("1/5 Baixando áudio e metadados do YouTube...")
        with yt_dlp.YoutubeDL(ydl_opts) as ydl:
            info = ydl.extract_info(youtube_url, download=True)
            yt_id = info.get('id', 'desconhecido')
            title = info.get('title', 'Sem Título')
            artist = info.get('artist') or info.get('uploader', 'Desconhecido')
            duration_sec = info.get('duration', 0)

        print("2/5 Carregando áudio e estimando o BPM...")
        y, sr = librosa.load(str(wav_path), sr=22050)
        tempo, _ = librosa.beat.beat_track(y=y[:sr * 60], sr=sr)
        bpm = int(round(float(tempo[0]) if hasattr(tempo, '__len__') else float(tempo)))

        print("3/5 Extraindo acordes (CQT + Viterbi)...")
        y_harm = librosa.effects.harmonic(y)
        hop_length = 2048
        chroma = librosa.feature.chroma_cqt(y=y_harm, sr=sr, hop_length=hop_length)

        norms = np.linalg.norm(chroma, axis=0, keepdims=True)
        chroma_norm = np.divide(chroma, norms, out=np.zeros_like(chroma), where=norms != 0)

        labels, templates = criar_templates_acordes()
        similaridade = templates @ chroma_norm

        exp_sim = np.exp((similaridade - np.max(similaridade, axis=0)) * temperature)
        probabilidades = exp_sim / np.sum(exp_sim, axis=0, keepdims=True)

        matriz_transicao = librosa.sequence.transition_loop(len(labels), inertia)
        estados = librosa.sequence.viterbi_discriminative(probabilidades, matriz_transicao)

        tempos_sec = librosa.frames_to_time(np.arange(len(estados)), sr=sr, hop_length=hop_length)

        chords_list = []
        if len(estados) > 0:
            acorde_atual = labels[estados[0]]
            inicio_ms = 0

            for idx in range(1, len(estados)):
                novo_acorde = labels[estados[idx]]
                if novo_acorde != acorde_atual:
                    fim_ms = int(tempos_sec[idx] * 1000)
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
                "endMs": int(duration_sec * 1000),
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
            "id": f"yt_{yt_id}",
            "title": title,
            "artist": artist,
            "bpm": bpm,
            "originalKey": "N/A",
            "youtubeId": yt_id,
            "chords": chords_list,
            "chordProLines": chordpro_lines,
        }

        output_file = output_dir / f"cifra_{yt_id}.json"
        with open(output_file, "w", encoding="utf-8") as f:
            json.dump(song_chart, f, ensure_ascii=False, indent=2)

        print(f"Pronto! {len(chords_list)} acordes e {len(chordpro_lines)} linhas ChordPro salvos em: {output_file}")
        return output_file
    finally:
        if wav_path.exists():
            wav_path.unlink()


def main():
    parser = argparse.ArgumentParser(description="Extrai cifras e letras de um vídeo do YouTube para JSON.")
    parser.add_argument("url", help="URL completa do vídeo no YouTube")
    parser.add_argument("--inertia", type=float, default=0.92, help="Inércia do Viterbi (0.85 MPB/Jazz, 0.95 Pop)")
    parser.add_argument("--temp", type=float, default=10.0, help="Temperatura do Softmax")
    parser.add_argument("--min-ms", type=int, default=250, help="Duração mínima de um acorde em ms")
    parser.add_argument("--no-whisper", action="store_true", help="Pula o fallback do faster-whisper caso o LRCLIB não encontre a letra")
    parser.add_argument("--lang", default="pt", help="Idioma para transcrição no Whisper (padrão: pt)")
    args = parser.parse_args()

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
    )


if __name__ == "__main__":
    main()
