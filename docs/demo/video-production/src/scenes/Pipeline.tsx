import React from 'react'
import {blue,ink,slate,serif} from '../theme'
type Point=[number,number]
const gold='#B36A00', violet='#7040A0'
const traces:[Point[],string,number][]=[
 [[[465,355],[520,355],[520,464],[580,464]],'#00747A',2],
 [[[465,705],[520,705],[520,566],[580,566]],'#087649',3],
 [[[880,515],[990,515]],gold,5],
 [[[1340,515],[1435,515]],gold,8],
 [[[1620,580],[1620,662]],gold,8],
 [[[1770,705],[1830,705],[1830,326],[1770,326]],violet,10],
 [[[1480,747],[730,747],[730,623]],violet,11],
 [[[1165,403],[1165,203],[280,203],[280,282]],'#1455B9',7],
]

// Manhattan arc length keeps pulses on the same vertices used by the stroke.
function at(points:Point[],fraction:number){
 const spans=points.slice(1).map(([x,y],i)=>Math.abs(x-points[i][0])+Math.abs(y-points[i][1]))
 let left=spans.reduce((a,b)=>a+b)*fraction
 for(let i=0;i<spans.length;i++){
  if(left<=spans[i])return points[i].map((n,j)=>n+(points[i+1][j]-n)*left/spans[i])
  left-=spans[i]
 }
 return points.at(-1)!
}
const labels=[
 'From a signal to a saved journey','Four threads, one journey','T0 handles the screen and controls','T1 collects location fixes','272 slots keep commands in reach','T2 owns the session','Each fix must pass validation','The screen gets a snapshot','32 points or 5 seconds','A full queue can break the track','T3 writes in order','The final commit comes first'
]
export function Pipeline({k,t}:{k:number,t:number}){
 const box=(x:number,y:number,w:number,h:number,title:string,lines:string[],active:boolean,c=blue)=>
 <g transform={`translate(${x} ${y})`}>
 <rect width={w} height={h} fill={active?'#E7F0FF':'#fff'} stroke={active?c:'#AABCD2'} strokeWidth={active?4:2} rx={14}/>
 <text x={w/2} y={48} fontSize={33} fontWeight={650} fill={c}>{title}</text>
 {lines.map((s,i)=><text key={s} x={w/2} y={90+i*35} fontSize={27} fill={ink}>{s}</text>)}</g>
 return <svg width="1920" height="930" textAnchor="middle">
 <text x="960" y="119" fontFamily={serif} fontSize="75" fill={blue}>{labels[k]}</text>
 {traces.map(([pts,color,start],i)=>{
 const [x,y]=at(pts,(t*.65+i*.29)%1)
 return <g key={i} opacity={k>=start?1:.24}>
 <defs><marker id={'tip'+i} markerWidth="6" markerHeight="6" refX="6" refY="3" orient="auto"><path d="M0 0L6 3L0 6Z" fill={color}/></marker></defs>
 <polyline points={pts.join(' ')} stroke={color} strokeWidth="4" fill="none" markerEnd={`url(#tip${i})`}/>
 {k>=start&&<circle cx={x} cy={y} r={10} fill={color}/>}</g>})}
 {box(95,282,370,160,'T0   Main',['Compose UI & lifecycle','Permissions & alerts'],k===2||k===7,'#00747A')}
 {box(95,623,370,164,'T1   Acquisition',['LocationManager','GNSS fixes'],k===3,'#126842')}
 {box(580,407,300,216,'Inbox FIFO',['272 events','256 fixes max','16 reserved'],k===4)}
 {box(990,403,350,224,'T2   Processing',['Validate fixes','Speed & distance','Segment breaks'],k===5||k===6)}
 {box(1435,450,370,130,'Storage FIFO',['Up to 8 in flight'],k===8||k===9)}
 {box(1480,662,290,170,'T3   Storage',['Room writes','Checkpoints'],k===10,violet)}
 {box(1480,268,290,132,'SQLite',['Transaction'],k===11,violet)}
 <g fontSize="28" fill={slate}>
 <text x="719" y="186" fill="#1455B9">StateFlow snapshots</text>
 <text x="282" y="482">Commands</text><text x="282" y="596">Immutable fixes</text>
 <text x="1100" y="795" fill={violet} fontWeight="bold">{k===11?'Final commit acknowledged':'Commit acknowledgements'}</text>
 <text x="960" y="893" fontSize="32">{['','', 'Non-blocking submission  /  Notification updates','HandlerThread   •   Generation tokens   •   Network fallback for preview','First in, first out','One writer for session state','Invalid readings stay out of the totals','Read-only UI state','Batch size and time limits','Backpressure  /  Skipped fixes start a gap','Ordered transactions',''][k]||''}</text>
 </g></svg>
}
