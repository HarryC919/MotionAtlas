"""Check timing and extract cue and transition sheets from the encoded preview."""
import json
from pathlib import Path
import subprocess as sp
import sys
import numpy as np
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1]
movie = Path(sys.argv[1]).resolve()
frames = root/'output/frames'
frames.mkdir(exist_ok=True)
ts = (root/'src/config/timing.ts').read_text()
scenes, cues = [json.loads(ts.split(key)[1].split(';\n')[0]) for key in ('SCENE_LIST: SceneTiming[] = ', 'SUBTITLE_CUES: SubtitleCue[] = ')]
probe = json.loads(sp.check_output(['ffprobe','-v','error','-show_streams','-of','json',movie]))
v,a = probe['streams'][:2]
print(v['codec_name'],v['width'],v['height'],v['avg_frame_rate'],v['color_space'],v['pix_fmt'],v['duration'],a['codec_name'],a['sample_rate'],a['channels'])
assert len(scenes)==7 and abs(float(v['duration'])-sum([scenes[-1][key] for key in ['startFrame','durationInFrames']])/60)<.06
assert all(x['endSec']<=y['startSec'] for x,y in zip(cues,cues[1:]))
def pcm(path):
    return np.frombuffer(sp.check_output(['ffmpeg','-v','error','-i',path,'-ac','1','-ar','4000','-f','f32le','-']),dtype='<f4')
mix=pcm(movie)
for s in scenes:
    start=round((s['startFrame']+s['audioOffsetInSceneFrames'])*4000/60)
    voice=pcm(root/'public'/s['audioFile'])
    clip=mix[start-800:start+len(voice)+800]
    fft=2**(len(clip)+len(voice)).bit_length()
    corr=np.fft.irfft(np.fft.rfft(clip,fft)*np.fft.rfft(voice,fft).conj())[:1601]
    print(s['title'], 'offset ms', (corr.argmax()-800)/4, 'similarity',round(float(corr.max()/np.linalg.norm(clip)/np.linalg.norm(voice)),3))
def sheet(times,name,cols):
    page=Image.new('RGB',(cols*384,((len(times)+cols-1)//cols)*216))
    for i,t in enumerate(times):
        path=frames/f'{t:07.3f}.png'
        sp.run(['ffmpeg','-v','error','-y','-ss',str(t),'-i',movie,'-frames:v','1',path],check=True)
        with Image.open(path) as img:
            page.paste(img.resize((384,216)),(i%cols*384,i//cols*216))
    page.save(frames/(name+'.jpg'),quality=92)
for i in range((len(cues)+13)//14):
    sheet([(c['startSec']+c['endSec'])/2 for c in cues[i*14:i*14+14]],str(i),3)
sheet([s['startFrame']/60+d for s in scenes[1:] for d in [-.1,.15,.4]],'cuts',3)
