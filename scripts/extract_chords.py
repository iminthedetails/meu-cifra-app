import argparse
import json
from pathlib import Path
import numpy as np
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


def gerar_cifra_json(
    youtube_url: str,
    output_dir: Path,
    inertia: float = 0.92,
    temperature: float = 10.0,
    min_ms: int = 250,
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
        print("1/4 Baixando áudio e metadados do YouTube...")
        with yt_dlp.YoutubeDL(ydl_opts) as ydl:
            info = ydl.extract_info(youtube_url, download=True)
            yt_id = info.get('id', 'desconhecido')
            title = info.get('title', 'Sem Título')
            artist = info.get('artist') or info.get('uploader', 'Desconhecido')
            duration_sec = info.get('duration', 0)

        print("2/4 Carregando áudio e estimando o BPM...")
        y, sr = librosa.load(str(wav_path), sr=22050)
        tempo, _ = librosa.beat.beat_track(y=y[:sr * 60], sr=sr)
        bpm = int(round(float(tempo[0]) if hasattr(tempo, '__len__') else float(tempo)))

        print("3/4 Extraindo acordes (CQT + Viterbi)...")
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

        print("4/4 Montando JSON compatível com SongChart...")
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

        song_chart = {
            "id": f"yt_{yt_id}",
            "title": title,
            "artist": artist,
            "bpm": bpm,
            "originalKey": "N/A",
            "youtubeId": yt_id,
            "chords": chords_list,
        }

        output_file = output_dir / f"cifra_{yt_id}.json"
        with open(output_file, "w", encoding="utf-8") as f:
            json.dump(song_chart, f, ensure_ascii=False, indent=2)

        print(f"Pronto! {len(chords_list)} acordes salvos em: {output_file}")
        return output_file
    finally:
        if wav_path.exists():
            wav_path.unlink()


def main():
    parser = argparse.ArgumentParser(description="Extrai cifras de um vídeo do YouTube para JSON.")
    parser.add_argument("url", help="URL completa do vídeo no YouTube")
    parser.add_argument("--inertia", type=float, default=0.92, help="Inércia do Viterbi (0.85 MPB/Jazz, 0.95 Pop)")
    parser.add_argument("--temp", type=float, default=10.0, help="Temperatura do Softmax")
    parser.add_argument("--min-ms", type=int, default=250, help="Duração mínima de um acorde em ms")
    args = parser.parse_args()

    script_dir = Path(__file__).resolve().parent
    output_dir = script_dir / "output"
    gerar_cifra_json(args.url, output_dir, args.inertia, args.temp, args.min_ms)


if __name__ == "__main__":
    main()
