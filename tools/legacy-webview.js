// Platform features used by the detailed screens on Android TV 8/9 factory WebViews.
(function () {
  'use strict';
  function define(target, name, implementation) {
    if (!(name in target)) Object.defineProperty(target,name,{value:implementation,configurable:true,writable:true});
  }
  define(window,'globalThis',window);
  define(Object,'hasOwn',function(object,key) {
    return Object.prototype.hasOwnProperty.call(object,key);
  });
  define(Array.prototype,'at',function(index) {
    var position=Math.trunc(Number(index)) || 0;
    return this[position<0 ? this.length+position : position];
  });
  define(String.prototype,'at',function(index) {return Array.prototype.at.call(this,index);});
  define(Array.prototype,'flat',function(depth) {
    var levels=depth===undefined?1:Math.max(0,Math.floor(depth));
    function flatten(input,n,out) {
      input.forEach(function(value){if(n>0&&Array.isArray(value))flatten(value,n-1,out);else out.push(value);});
      return out;
    }
    return flatten(this,levels,[]);
  });
  define(Array.prototype,'flatMap',function(mapper,context){return this.map(mapper,context).flat();});
  define(Object,'fromEntries',function(entries) {
    var result={};
    for(var entry of entries)Object.defineProperty(result,entry[0],{value:entry[1],configurable:true,enumerable:true,writable:true});
    return result;
  });
  function replaceChildren() {
    var nodes=document.createDocumentFragment();
    nodes.append.apply(nodes,arguments);
    while(this.firstChild)this.removeChild(this.firstChild);
    this.appendChild(nodes);
  }
  define(Element.prototype,'replaceChildren',replaceChildren);
  define(DocumentFragment.prototype,'replaceChildren',replaceChildren);
})();
