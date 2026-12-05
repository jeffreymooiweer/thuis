/* Fixed-height virtual rows. Stable keys preserve remote focus during metadata updates. */
window.ThuisGuideWindow={create({root,render,onVisible,onBoundary,header,footer}){
 let rows=[],height=1,frame=0,closed=false,anchor=null,moving=false;
 const nodes=new Map(),canvas=document.createElement('div');canvas.className='guide-canvas';root.replaceChildren(header,canvas,footer);
 const controls=node=>[...node.querySelectorAll('.focusable')].filter(n=>!n.disabled&&n.offsetWidth&&n.offsetHeight);
 function select(buttons,position){
  if(!buttons.length)return null;
  if(!position||position.channel)return buttons[0];
  const programs=buttons.filter(n=>n.dataset.start&&n.dataset.end);
  if(programs.length&&position.time!=null)return programs.sort((a,b)=>{
   const distance=n=>position.time<+n.dataset.start?+n.dataset.start-position.time:position.time>=+n.dataset.end?position.time-+n.dataset.end+.01:0;
   return distance(a)-distance(b);
  })[0];
  // A missing EPG row or sport bundle is still reachable; retain the time anchor
  // so the next populated channel returns to the same place on the timeline.
  if(position.time!=null)return buttons[0];
  return buttons.sort((a,b)=>{const x=a.getBoundingClientRect(),y=b.getBoundingClientRect();return Math.abs(x.left+x.width/2-position.x)-Math.abs(y.left+y.width/2-position.x);})[0];
 }
 function position(node){if(node?.dataset.start&&node?.dataset.end)return {time:(+node.dataset.start + +node.dataset.end)/2};const r=node?.getBoundingClientRect();return node?.matches('.guide-channel')?{channel:true}:r?{x:r.left+r.width/2}:null;}
 function focusNode(node){if(!node)return;moving=true;node.focus({preventScroll:true});moving=false;}
 function resetAnchor(){if(!moving)anchor=null;}
 root.addEventListener('focusin',resetAnchor);
 function draw(){
  frame=0;if(closed)return;
  const first=Math.max(0,Math.floor((root.scrollTop-header.offsetHeight)/height)-4),last=Math.min(rows.length,first+Math.ceil(root.clientHeight/height)+10),focus=document.activeElement?.closest('[data-guide-key]')?.dataset.guideKey,wanted=new Set(rows.slice(first,last).map(r=>r.key));
  if(focus&&rows.some(r=>r.key===focus))wanted.add(focus);
  for(const [key,node]of nodes)if(!wanted.has(key)){node.remove();nodes.delete(key);}
  let cursor=canvas.firstElementChild;
  for(let i=0;i<rows.length;i++){
   const row=rows[i];if(!wanted.has(row.key))continue;
   let node=nodes.get(row.key);const signature=row.signature||JSON.stringify(row);
   if(!node||node._signature!==signature){
    const active=node?.contains(document.activeElement)?{data:{...document.activeElement.dataset},position:anchor||position(document.activeElement)}:null,newNode=render(row,i);
    newNode.dataset.guideKey=row.key;newNode.classList.add('guide-virtual-row');newNode._signature=signature;newNode.style.top=i*height+'px';newNode.style.height=height+'px';newNode.dataset.rowIndex=i;
    if(node){if(cursor===node)cursor=newNode;node.replaceWith(newNode);}else canvas.append(newNode);nodes.set(row.key,newNode);node=newNode;
    if(active){const buttons=controls(node),target=buttons.find(n=>n.dataset.id===active.data.id&&n.dataset.action===active.data.action)||select(buttons,active.position);focusNode(target);}
   }
   if(node!==cursor){const active=node.contains(document.activeElement)?document.activeElement:null;canvas.insertBefore(node,cursor);focusNode(active);}cursor=node.nextElementSibling;
   node.style.top=i*height+'px';node.style.height=height+'px';node.dataset.rowIndex=i;
  }
  canvas.style.height=rows.length*height+'px';onVisible?.(rows.slice(first,last));
 }
 function schedule(){if(!frame)frame=requestAnimationFrame(draw);}
 root.addEventListener('scroll',schedule,{passive:true});const resize=new ResizeObserver(schedule);resize.observe(root);
 function focus(index){
  if(index<0||index>=rows.length)return false;
  const top=index*height+header.offsetHeight;
  if(top<root.scrollTop+header.offsetHeight)root.scrollTop=Math.max(0,top-header.offsetHeight);
  else if(top+height>root.scrollTop+root.clientHeight)root.scrollTop=top+height-root.clientHeight;
  draw();focusNode(select(controls(nodes.get(rows[index].key)),anchor));return true;
 }
 return {
  update(next,rowHeight,reset=false){const oldIndex=Math.max(0,Math.floor(root.scrollTop/height)),key=rows[oldIndex]?.key,delta=root.scrollTop-oldIndex*height;rows=next;height=Math.max(1,rowHeight);if(reset){root.scrollTop=0;anchor=null;}else if(key){const i=rows.findIndex(r=>r.key===key);if(i>=0)root.scrollTop=i*height+delta;}draw();},
  focusEdge(last=false,from){anchor=from?.closest('#liveTabs')?{channel:true}:from?.dataset.action==='browse:liveNow'?{time:Date.now()}:position(from);return focus(last?rows.length-1:0);},
  navigate(key){const node=document.activeElement?.closest('[data-guide-key]');if(!node||!root.contains(node)||!['ArrowUp','ArrowDown'].includes(key))return false;anchor=anchor||position(document.activeElement);const i=Number(node.dataset.rowIndex);if(!focus(i+(key==='ArrowDown'?1:-1)))onBoundary?.(key);return true;},
  destroy(){closed=true;cancelAnimationFrame(frame);resize.disconnect();root.removeEventListener('scroll',schedule);root.removeEventListener('focusin',resetAnchor);},
  get count(){return nodes.size;}
 };
}};
