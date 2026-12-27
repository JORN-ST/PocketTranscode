"""PocketTranscode 0.1 — konwersja SDR do MP4."""
import argparse
import json
import subprocess as sp
import tempfile
from pathlib import Path
from fractions import Fraction


BIN = Path(__file__).resolve().parent / "bin"


def executable(name):
    return str(BIN / name) if BIN.is_dir() else name


def probe(path):
    data = json.loads(sp.check_output([
        executable('ffprobe'), '-v', 'error', '-show_streams', '-of', 'json', str(path)]))
    streams = data['streams']
    video = next((s for s in streams if s['codec_type'] == 'video'
                  and not s.get('disposition', {}).get('attached_pic')), None)
    if not video:
        raise ValueError('Brak obrazu.')
    return video, any(s['codec_type'] == 'audio' for s in streams)


def dimensions(video, limit):
    w, h = video['width'], video['height']
    sar = video.get('sample_aspect_ratio', '1:1')
    if sar not in ('N/A', '0:1'):
        w *= float(Fraction(sar.replace(':', '/')))
    rotation = next((s['rotation'] for s in video.get('side_data_list', [])
                     if 'rotation' in s), 0)
    if abs(rotation) % 180 == 90:
        w, h = h, w
    ratio = min(1, limit / max(w, h))
    return tuple(max(2, 2 * round(x * ratio / 2)) for x in (w, h))


def routes(mode, vk, hw):
    for gpu, codec in [(True, True), (False, True), (True, False), (False, False)]:
        if mode == 'cpu' and (gpu or codec):
            continue
        if mode == 'vulkan' and not gpu:
            continue
        if mode == 'media' and not codec:
            continue
        if (not gpu or vk) and (not codec or hw):
            yield gpu, codec


def convert(args):
    src, dst = args.source.resolve(strict=True), args.output.absolute()
    if dst.suffix.lower() != '.mp4' or dst.exists() or dst.is_symlink():
        raise ValueError('Podaj nową nazwę z rozszerzeniem .mp4.')
    v, audio = probe(src)
    if v.get('color_transfer') in ('smpte2084', 'arib-std-b67'):
        raise ValueError('HDR wymaga osobnego mapowania tonów.')
    w, h = dimensions(v, args.size)
    base = [executable('ffmpeg'), '-hide_banner']
    enc = sp.check_output(base + ['-encoders'], text=True)
    filters = sp.check_output(base + ['-filters'], text=True)
    name = args.codec
    software = 'libx264' if name == 'h264' else 'libx265'
    hardware = name + '_mediacodec'
    with tempfile.TemporaryDirectory(dir=dst.parent) as tmp:
        out = Path(tmp) / 'temp.mp4'
        for gpu, hw in routes(args.mode, 'scale_vulkan' in filters, hardware in enc):
            if not hw and software not in enc:
                continue
            cmd = base + ['-y', '-xerror', '-v', 'warning', '-stats']
            if gpu:
                cmd += ['-init_hw_device', 'vulkan=vk', '-filter_hw_device', 'vk']
                vf = (f'format=yuv420p,hwupload,scale_vulkan=w={w}:h={h},'
                      'hwdownload,format=yuv420p')
            else:
                vf = f'scale={w}:{h}:flags=bicubic,format=yuv420p'
            cmd += ['-threads', '0', '-i', str(src), '-map', '0:V:0',
                    '-map', '0:a:0?', '-vf', vf + ',setsar=1']
            if hw:
                rate = args.kbps or max(600, round(w*h*(0.003 if name=='h264' else 0.002)))
                cmd += ['-c:v', hardware, '-b:v', f'{rate}k', '-pix_fmt', 'nv12']
            else:
                cmd += ['-c:v', software, '-preset', 'veryfast', '-threads', '0']
                cmd += (['-b:v', f'{args.kbps}k'] if args.kbps else
                        ['-crf', '22' if name == 'h264' else '26'])
            cmd += ['-c:a', 'aac', '-ac', '2', '-b:a', '128k',
                    '-movflags', '+faststart', str(out)]
            print(f"{w}×{h} | {'Vulkan' if gpu else 'CPU'} | {hardware if hw else software}", flush=True)
            if sp.run(cmd).returncode:
                continue
            try:
                result, sound = probe(out)
                if (result['codec_name'], result['width'], result['height'], sound) != (name,w,h,audio):
                    raise ValueError('Nieprawidłowe strumienie wyjściowe.')
            except (ValueError, sp.CalledProcessError) as err:
                print(err)
                continue
            if dst.exists() or dst.is_symlink():
                raise FileExistsError(dst)
            out.rename(dst)
            print('Zapisano', dst)
            return
    raise RuntimeError('Brak działającej konfiguracji. Sprawdź log FFmpeg i dostępne kodeki.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--size', type=int, choices=[640,854,1280,1920,3840], default=1280)
    parser.add_argument('--codec', choices=['h264','hevc'], default='h264')
    parser.add_argument('--mode', choices=['auto','cpu','vulkan','media'], default='auto')
    parser.add_argument('--kbps', type=int)
    args = parser.parse_args()
    if args.kbps is not None and args.kbps <= 0:
        parser.error('Bitrate musi być dodatni.')
    try:
        convert(args)
    except (OSError, ValueError, RuntimeError, sp.CalledProcessError) as error:
        parser.exit(1, str(error)+'\n')
    except KeyboardInterrupt:
        parser.exit(130, 'Anulowano.\n')
