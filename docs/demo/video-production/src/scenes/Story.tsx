import React from 'react'
import {AbsoluteFill,Img,staticFile,OffthreadVideo,Freeze,interpolate} from 'remotion'
import {MotionAtlasIcon} from '../components/MotionAtlasIcon'
import {ModeIcon} from '../components/ModeIcons'
import {blue,ink,slate,paper,serif,script,modes,colors} from '../theme'
import {CAPTURED_RECORDINGS as clips} from '../config/recordings'
import {VIDEO_CONFIG} from '../config/videoConfig'
import {screens} from '../config/screens'
import {fadeIn} from '../animations/motion'

// Source frames 57, 148 and 255 are the first selected frames for Rail, Air and Water.
// Map them to Heart's word onsets relative to the "Choose Road" caption.
function LiveModes({src, elapsed}:{src:string, elapsed:number}){
 const frame=Math.round(interpolate(elapsed,[0,.94,1.52,1.92,3.55],[0,57,148,255,346],{
  extrapolateLeft:'clamp',extrapolateRight:'clamp'
 }))
 return <Freeze frame={frame}><OffthreadVideo muted src={staticFile(src)} style={{width:'100%'}}/></Freeze>
}

type Shot=[number,string,string,number?,number?]
const chapters:Shot[][]=[
 [[1,'Before you start','Preview your speed on the Live screen'],[1,'A dial for every trip','Road   /   Rail   /   Air   /   Water',120,860],[1,'A change of scale','Walk   12 km/h     •     Flight   1,200 km/h'],[1,'Just a glance','Preview keeps history clear'],[4,'Beyond speed','GPS altitude and accuracy',137,896],[5,'Follow the line','Live Map in route-only mode'],[22,'Set your units','Choose by transport type',55,900]],
 [[6,'Start recording','Distance and duration',110,1140],[6,'Screen locked?','Recording continues in the background'],[7,'Pause from here','Recording controls in the notification',448,230],[8,'Take a break','Tap Resume to start a new segment'],[9,'Stop and save','Confirm before finishing',530,456],[10,'Journey saved','Confirmed after the final commit',365,510]],
 [[11,'Your Atlas','Filter by mode or date'],[12,'Open a journey','From history to route details'],[14,'Read the profile','Speed and GPS altitude',520,825],[15,'Make it yours','Edit notes and export GPX or CSV'],[17,'Travel Passport','One stamp for each mode',714,570],[18,'Travel Calendar','Revisit a day',541,757],[19,'Share your travels','A 1,080 px poster, made on device']]
]
export function Demo({n,k,u,t}:{n:number,k:number,u:number,t:number}){
 let [id,title,detail,top=0,h=1527]=chapters[n][k]
 if(n===2&&k===1&&u>1.4)id=13
 if(n===2&&k===3&&u>1.7){id=16;top=880;h=503}
 const video=VIDEO_CONFIG.useCapturedRecordings&&(n===0&&k<2?clips.liveModeVideoSrc:n===1&&k<2?clips.recordingVideoSrc:null)
 const mode=n===0&&k===2?(u<3.25?160:660):0
 if(video||mode){top=0;h=696*2400/1080}
 if(id===19){const pull=1-fadeIn(u*60,56,90);top=124*pull;h=1527-627*pull}
 const w=Math.min(880,840*696/h), height=w*h/696
 const a=fadeIn(u*60,0,22)
 return <AbsoluteFill>
 <div style={{position:'absolute',left:125,top:286,width:794,transform:`translateY(${15*(1-a)}px)`}}>
 <div style={{display:'flex',gap:23,alignItems:'center',fontSize:34,fontWeight:500,color:slate}}>
 {['Live','Recording','Explore'][n]}
 <svg width="228" height="28">{chapters[n].map((_,i)=><rect key={i} x={i*32} y={10} width={24} height={7} rx={3} fill={i<=k?blue:'#CCD8E5'}/>)}</svg></div>
 <div style={{fontFamily:serif,fontSize:96,lineHeight:1.04,letterSpacing:-3,margin:'38px 0 28px',opacity:.4+.6*a}}>{title}</div>
 <div style={{fontSize:38,lineHeight:1.35,color:ink}}>{detail}</div>
 <div style={{marginTop:72,color:slate,fontSize:28}}>Synthetic demo</div>
 </div>
 <div style={{position:'absolute',left:1375-w/2,top:480-height/2,width:w,height,overflow:'hidden',borderRadius:h===1527?29:16,boxShadow:'0 0 0 2px #BDCCDC, 0 20px 50px #01216914',transform:`scale(${.98+.02*a+.012*Math.sin(t*.8)})`}}>
  {video&&n===0?<LiveModes src={video} elapsed={k===0?0:u}/>:video?<OffthreadVideo muted playbackRate={1.25} src={staticFile(video)} style={{width:'100%'}}/>:<Img src={staticFile(mode?'recordings/mode_'+mode+'.png':screens[id])} style={{width:'100%',display:'block',marginTop:-top*w/696}}/>}
 </div></AbsoluteFill>
}
export function Identity({end,t,k}:{end:boolean,t:number,k:number}){
 const a=fadeIn(t*60,24,160)
 return <AbsoluteFill style={{alignItems:'center',textAlign:'center'}}>
 <svg width="1920" height="960" style={{position:'absolute'}}>
 {modes.map((m,i)=>{
 const side=i%2?1:-1, y=i<2?-1:1
 return <g key={m} transform={`translate(960 ${end?167:310}) scale(${side} ${y})`}>
 <path d="M90 0H335Q380 0 420 40L510 130Q550 170 600 170H990" fill="none" stroke={colors[i]} strokeWidth="5" opacity=".45" pathLength="1" strokeDasharray="1" strokeDashoffset={end?0:a*.48}/>
 </g>})}</svg>
 {modes.map((m,i)=><div key={m} style={{position:'absolute',left:915+(i%2?1:-1)*(800-525*a),top:(end?122:265)+(i<2?-1:1)*(170-170*a),width:90,height:90,background:paper,display:'grid',placeItems:'center',borderRadius:50,opacity:end?0:1-a}}><ModeIcon mode={m} size={65} color={colors[i]}/></div>)}
 <MotionAtlasIcon size={end?178:248} progress={fadeIn(t*60,0,150)} style={{marginTop:end?78:186,position:"relative"}}/>
 <div style={{fontSize:end?112:152,fontWeight:650,letterSpacing:-7,marginTop:23}}>MotionAtlas</div>
 <div style={{fontFamily:script,fontSize:end?59:78,marginTop:4}}>Every journey, honestly measured.</div>
 {end?<><div style={{fontSize:40,color:ink,marginTop:40}}>{k===0?'Road, Rail, Air and Water   /   Local recording on four threads':k===1?'On the roadmap: Photo notes, GPX import and encrypted backup':'MIT License   /   Android 10+ on ARM'}</div>
 <div style={{fontSize:54,fontWeight:600,marginTop:40}}>github.com/HarryC919/MotionAtlas</div>
 <div style={{background:blue,color:'white',padding:'17px 36px',borderRadius:14,fontSize:36,marginTop:23}}>GitHub Releases　↓　MotionAtlas-v1.1.0.apk</div>
 <div style={{fontSize:26,color:slate,marginTop:48}}>AI models used in this project: GPT-6.3-Astra, Gemini-4-Neon &amp; Kimi-K3.1-Pro.</div></>:<div style={{fontSize:35,marginTop:54,color:slate,opacity:a}}>Open Source · Android 10+ · v1.1.0</div>}
 </AbsoluteFill>
}
export function Tunnel({t,k,entry,restore}:{t:number,k:number,entry:number,restore:number}){
 return <AbsoluteFill style={{textAlign:'center'}}>
 <div style={{fontFamily:serif,fontSize:98,marginTop:145}}>{['A gap in the recording','Into the tunnel','Where did the signal go?','The gap stays visible','Your history stays local'][k]}</div>
 <svg width="1920" height="565">
 <path d="M0 354H220Q270 354 330 294L389 235Q430 190 494 190H704" fill="none" stroke={blue} strokeWidth="12" pathLength="1" strokeDasharray="1" strokeDashoffset={1-Math.min(1,t/(entry+2.4))}/>
 <path d="M1216 190H1410Q1460 190 1510 240L1616 346Q1660 390 1720 390H1920" fill="none" stroke={blue} strokeWidth="12" pathLength="1" strokeDasharray="1" strokeDashoffset={1-Math.max(0,Math.min(1,(t-restore)/2.8))}/>
 {[704,1216].map((x,i)=><circle key={x} cx={x} cy="190" r="18" stroke={blue} strokeWidth="9" fill="white" opacity={fadeIn((t-(i?restore:entry+2.3))*60,0)}/>)}
 {Array.from({length:9},(_,i)=><path key={i} d="M805 260V178A155 155 0 0 1 1115 178V260" transform={`translate(${i*12} ${i*5}) scale(${1-i*.012})`} stroke={slate} strokeWidth="4" opacity={1-i*.1} fill="none"/>)}
 <text opacity={fadeIn((t-entry-2.3)*60,0)} x="960" y="221" fontSize="41" fill={slate} textAnchor="middle">GPS lost</text>
 <g fontSize="44" fill={ink} textAnchor="middle">
 {k===4?<text x="960" y="474">No account required. No cloud sync.</text>:<>
 <text x="610" y="295" opacity={fadeIn((t-entry-2.3)*60,0)}>Last known fix</text>
 <text x="1310" y="295" opacity={fadeIn((t-restore)*60,0)}>Signal restored</text></>}
 </g>
 </svg></AbsoluteFill>
}
