const fs=require('fs');const {JSDOM}=require('jsdom');
const html=fs.readFileSync(process.argv[2],'utf8');const board=process.argv[3]==='board';
let work=[];
const dom=new JSDOM(html,{runScripts:'dangerously',url:'http://x/?day=20270112'+(board?'#board':''),beforeParse(w){
 w.CanvasRenderingContext2D=class{};const ctx=Object.assign(Object.create(w.CanvasRenderingContext2D.prototype),{putImageData(){},fillRect(){},drawImage(){}});
 w.HTMLCanvasElement.prototype.getContext=()=>ctx; w.ImageData=class{constructor(d,a,b){this.data=d}};
 w.requestAnimationFrame=(cb)=>setTimeout(()=>{const t0=performance.now();cb(t0);work.push([w.__stratoflick&&w.__stratoflick.phase?w.__stratoflick.phase():'board',performance.now()-t0])},16);
}});
const w=dom.window;
setTimeout(()=>{work=[]; if(!board) w.document.getElementById('game').dispatchEvent(new w.MouseEvent('pointerdown',{clientX:500,clientY:300,button:0}));},2000);
setTimeout(()=>{const by={};for(const [p,t] of work){(by[p]=by[p]||[]).push(t)}
 for(const p in by){const a=by[p].sort((x,y)=>x-y);console.log(p||'-',a.length,'median',a[a.length>>1].toFixed(2),'p95',a[Math.floor(a.length*.95)].toFixed(2),'max',a[a.length-1].toFixed(2))};process.exit(0)}, board?6000:80000);
