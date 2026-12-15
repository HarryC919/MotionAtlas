"""Local neural scratch read and matched voice auditions."""
import argparse
import json
import subprocess
import numpy as np
from kokoro_onnx import Kokoro
from generate_tts_and_srt import PROD_DIR, AUDIO_DIR, SCENES

cache = PROD_DIR / '.cache/kokoro'
parser = argparse.ArgumentParser()
parser.add_argument('--samples', action='store_true')
parser.add_argument('--voice', default='af_heart')
parser.add_argument('--speed', type=float, default=1.0)
parser.add_argument('--only', type=int, choices=range(1,8))
args = parser.parse_args()
engine = Kokoro(str(cache/'kokoro-v1.0.int8.onnx'), str(cache/'voices-v1.0.bin'))
names = {'MotionAtlas':'Motion Atlas', 'GPS':'G P S', 'GPX':'gee pee ex', 'CSV':'see ess vee',
         'APK':'A-P-K', 'GitHub':'Git Hub'}

def read(lines, voice, target):
    samples, durations = [], []
    for line in lines:
        for key, value in names.items():
            line = line.replace(key, value)
        x, rate = engine.create(line, voice=voice, lang='en-gb' if voice.startswith('b') else 'en-us',
                                speed=args.speed * (1.06 if "MIT license" in line else 1.0))
        assert rate == 24000
        silence = round(rate * (.46 if line.endswith('?') else .32))
        samples.extend([x, np.zeros(silence)])
        durations.append((len(x)+silence)/rate)
    print(target.name,round(sum(durations),2),flush=True)
    subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar','24000','-ac','1','-i','-',
                    '-af','loudnorm=I=-16:TP=-2:LRA=8:dual_mono=true','-ar','48000','-ac','2',str(target)],
                   input=np.concatenate(samples).astype('<f4').tobytes(),check=True)
    if not args.samples:
        target.with_suffix('.json').write_text(json.dumps(durations))

if args.samples:
    for name in ['af_heart','am_michael','bm_george']:
        read([SCENES[0]['clauses'][1],SCENES[3]['clauses'][0],SCENES[-1]['clauses'][-1]],
             name,PROD_DIR/'output'/f'{name}.wav')
else:
    AUDIO_DIR.mkdir(exist_ok=True,parents=True)
    for scene in (SCENES if not args.only else [SCENES[args.only-1]]):
        read(scene['clauses'],args.voice,AUDIO_DIR/(scene['id']+'.wav'))
