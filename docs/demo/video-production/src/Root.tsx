import React from 'react'
import {AbsoluteFill,Audio,Composition,Sequence,staticFile,useCurrentFrame} from 'remotion'
import {SCENE_LIST,SUBTITLE_CUES,TOTAL_DURATION_IN_FRAMES} from './config/timing'
import {VIDEO_CONFIG as config} from './config/videoConfig'
import {blue,paper,ink} from './theme'
import {Demo,Tunnel,Identity} from './scenes/Story'
import {Pipeline} from './scenes/Pipeline'
import {fadeIn} from './animations/motion'

function Chapter({n}:{n:number}){
 const f=useCurrentFrame(),s=SCENE_LIST[n],t=f/60,clock=(f+s.startFrame)/60
 const cues=SUBTITLE_CUES.filter(c=>c.sceneId===s.id)
 const k=Math.max(0,cues.filter(c=>clock>=c.startSec).length-1)
 const cueTime=(index:number)=>cues[index].startSec-s.startFrame/60
 const u=Math.max(0,clock-cues[k].startSec)
 return <AbsoluteFill style={{isolation:"isolate",backgroundColor:paper,opacity:n?fadeIn(f,0,config.transitionFrames):1}}>
 <svg width="1920" height="1080" style={{position:'absolute',zIndex:-1}}>
 {[0,1].map(j=><g key={j} transform={`translate(${j?1920:0} ${j?0:1080}) scale(${j?-1:1} ${j?1:-1}) translate(${Math.sin(t*.23)*22} 0)`}>
 {Array.from({length:21},(_,i)=><path key={i} d="M-90 730C350 610 81 395 490 340S760 -60 1130 -120" transform={`translate(${-i*27} ${-i*18})`} stroke="#DCE6F2" strokeWidth="1.6" fill="none"/>)}</g>)}</svg>
 {n===0||n===6?<Identity end={n===6} t={t} k={k}/>:n===3?<Tunnel t={t} k={k} entry={cueTime(1)} restore={cueTime(3)}/>:n===5?<Pipeline t={t} k={k}/>:<Demo  n={n===4?2:n-1} k={k} t={t} u={u}/>}
 {config.enableNarrationAudio&&<Sequence from={s.audioOffsetInSceneFrames}><Audio src={staticFile(s.audioFile)} volume={config.narrationVolume}/></Sequence>}
 </AbsoluteFill>
}
function Movie(){
 const t=useCurrentFrame()/60,cue=SUBTITLE_CUES.find(c=>t>=c.startSec&&t<c.endSec)
 return <AbsoluteFill style={{background:paper,fontFamily:'"Helvetica Neue",Arial,sans-serif',color:blue}}>
 {SCENE_LIST.map((s,i)=><Sequence key={s.id} from={s.startFrame} durationInFrames={s.durationInFrames}><Chapter n={i}/></Sequence>)}
 {config.enableBackgroundMusic&&<Audio volume={config.backgroundMusicPeakVolume} src={staticFile(config.backgroundMusicFile)}/>}
 {config.showSubtitles&&cue&&<div style={{position:'absolute',bottom:38,left:76,right:76,textAlign:'center',display:'flex',justifyContent:'center'}}>
 <div style={{fontSize:40,lineHeight:1.2,fontWeight:500,color:ink,background:'#FFFFFFF5',borderRadius:12,padding:'10px 26px',textWrap:'balance'}}>{cue.text}</div></div>}
 </AbsoluteFill>
}
export const RemotionRoot=()=> <Composition id="MotionAtlasDemo" component={Movie} durationInFrames={TOTAL_DURATION_IN_FRAMES} fps={60} width={1920} height={1080}/>
