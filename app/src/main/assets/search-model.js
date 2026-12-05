/* Identity-aware search merge. A matching name alone never means a playable library copy. */
(function(root){'use strict';
 const type=m=>['show','series','tv'].includes(m.type)?'tv':m.type;
 function key(m){const t=type(m),id=m.externalIds?.tmdb;if(!['movie','tv'].includes(t)||!/^[1-9]\d{0,11}$/.test(String(id||'')))return '';return t+':'+id;}
 function same(a,b){if(type(a)!==type(b)||!['movie','tv'].includes(type(a)))return false;for(const id of ['tmdb','imdb','tvdb'])if(a.externalIds?.[id]&&b.externalIds?.[id])return String(a.externalIds[id])===String(b.externalIds[id]);return false;}
 function merge(libraries,catalogue){const rows=[],byKey=new Map();for(const m of libraries||[]){const k=key(m),old=k&&byKey.get(k);if(old){if(!old.libraryCopies.some(c=>c.id===m.id))old.libraryCopies.push(m);continue;}const n={...m,libraryCopies:[m]};rows.push(n);if(k)byKey.set(k,n);}
  for(const m of catalogue||[]){const k=key(m),old=k&&byKey.get(k),copy={...m,libraryCopies:old?.libraryCopies||[]};if(old){rows[rows.indexOf(old)]=copy;byKey.set(k,copy);}else if(!rows.some(x=>x.id===m.id)){rows.push(copy);if(k)byKey.set(k,copy);}}
  return rows;
 }
 const api={type,key,same,merge};if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.ThuisSearchModel=api;
})(typeof window!=='undefined'?window:globalThis);
