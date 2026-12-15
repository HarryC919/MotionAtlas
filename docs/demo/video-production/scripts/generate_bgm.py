"""Original D major score. Render a stereo bed with phrase-level ducking."""
import re, json, wave
from pathlib import Path
import numpy as np

root = Path(__file__).resolve().parents[1]
source = (root/'src/config/timing.ts').read_text()
length = int(re.search(r'TOTAL_DURATION_IN_FRAMES = (\d+)',source)[1])*800
scenes = json.loads(source.split('SCENE_LIST: SceneTiming[] = ')[1].split(';')[0])
sr = 48000
music = np.zeros((length,2),dtype=np.float32)
beat = .625
def note(start, midi, duration, gain, pan, kind):
    a = round(start*sr)
    if a>=length: return
    part = music[a:a+round(duration*sr)]
    t = np.arange(len(part))/sr
    phase = t*2*np.pi*440*2**((midi-69)/12)
    if kind=='pad':
        y = (np.sin(phase)+.45*np.sin(phase*1.002))*np.sin(np.pi*t/duration)**1.6
    elif kind=='pulse':
        y = np.sin(phase-5*np.exp(-t*38))*np.exp(-t*13)
    else:
        y = (np.sin(phase)+.24*np.sin(2*phase)+.08*np.sin(3*phase))*np.exp(-t*3.3)
    y *= gain*np.minimum(1,t*100)*np.minimum(1,(duration-t)*12)
    part[:,0]+=y*(1-pan)
    part[:,1]+=y*(1+pan)
for i,start in enumerate(np.arange(0,length/sr,beat*4)):
    chord = [(38,57,61,64,66),(33,57,59,61,64),(35,54,57,61,62),(31,55,59,62,69)][i%4]
    for j,pitch in enumerate(chord):
        note(start,pitch,beat*6,.27 if j else .62,(-1)**j*.24,'pad')
    for j,k in enumerate([1,3,4,2,3,2,4,3]):
        if j in (3,6) or (i%4==3 and j>4): continue
        for delay,amp in [(0,.35),(.47,.07)]:
            note(start+j*beat/2+delay,chord[k]+(12 if j in (2,7) else 0),2,amp,(-1)**j*.36,'bell')
    if i>0:
        for b in (0,2): note(start+b*beat,35,.48,.48,0,'pulse')
gain = np.ones(length,dtype=np.float32)
for s in scenes:
    a=(s['startFrame']+s['audioOffsetInSceneFrames'])*800
    b=a+round(s['audioDurationSec']*sr)
    for x in range(max(0,a-24000),min(length,b+24000),480):
        gain[x:x+480]=min(gain[x],.5+.5*max(0,a-x,x-b)/24000)
gain[-sr*2:]*=np.linspace(1,0,sr*2)
music *= (.096/np.max(abs(music)))*gain[:,None]
path=root/'public/audio/bgm/motionatlas_bgm.wav'
path.parent.mkdir(parents=True,exist_ok=True)
with wave.open(str(path),'wb') as out:
    out.setparams((2,2,sr,0,'NONE',''))
    out.writeframes((music*32767).astype('<i2').tobytes())
