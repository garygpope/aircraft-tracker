const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const fixtures = require('./fixtures/city-photo-metadata.json');
const photograph = fixtures.find(p => p.title.endsWith('.jpg'));
const flag = fixtures.find(p => p.title.endsWith('.svg'));
const elements = new Map();
const element = () => ({textContent:'',src:'',alt:'',classList:{add(){},remove(){}},replaceChildren(...children){this.children=children;this.textContent=children.map(c=>c.textContent).join('');}});
let requests=[];
const context = {URL, URLSearchParams, Date, Map, AbortSignal,
  DOMParser: class {parseFromString(s){return {body:{textContent:s.replace(/<[^>]*>/g,'')}};}},
  Image: class {set src(value){this.onload();}},
  document:{getElementById(id){if(!elements.has(id))elements.set(id,element());return elements.get(id);},createElement:element},
  fetch: async url => {requests.push(url); if(url.includes('/summary/')) return {ok:true,json:async()=>({type:'standard',originalimage:{source:photograph.imageinfo[0].url}})};
    return {ok:true,json:async()=>({query:{pages:{one:photograph}}})};}
};
vm.createContext(context);
vm.runInContext(fs.readFileSync(path.join(__dirname,'../../main/resources/display/city-photos.js'),'utf8').replace(/^export /gm,''), context);
assert.equal(context.cityPhotograph(photograph,'Luxembourg'),true,'Real Luxembourg city panorama qualifies');
assert.equal(context.cityPhotograph(flag,'Luxembourg'),false,'The exact flag that caused the red banner must be rejected');
assert.equal(context.cityPhotograph(photograph,'Barcelona'),false,'Photograph must match the requested city');
function candidate(title, fields={}) {return {title,imageinfo:[{...photograph.imageinfo[0],...fields}]};}
for(const name of ['Flag_of_Luxembourg.jpg','Luxembourg map.jpg','Luxembourg logo.jpg','Luxembourg illustration.jpg','Luxembourg AI-generated skyline.jpg','Luxembourg skyline montage.jpg'])
  assert.equal(context.cityPhotograph(candidate('File:'+name),'Luxembourg'),false,name);
for(const fields of [{mime:'image/png'},{mediatype:'DRAWING'},{width:200},{width:700,height:1200},{metadata:[],extmetadata:{ImageDescription:{value:'Luxembourg city skyline'}}}])
  assert.equal(context.cityPhotograph(candidate(photograph.title,fields),'Luxembourg'),false,JSON.stringify(fields));
(async()=>{
  await context.setPhoto('Luxembourg');
  assert(requests[0].endsWith('/Luxembourg%20City'),'Country/city ambiguity resolved');
  assert.equal(elements.get('photo').src,photograph.imageinfo[0].url);
  assert.equal(elements.get('photo').alt,'Luxembourg city photograph');
  assert.equal(elements.get('credit').children[0].href,photograph.imageinfo[0].descriptionurl);
  const count=requests.length;context.clearPhoto();await context.setPhoto('Luxembourg');assert.equal(requests.length,count,'Good image cached');
  context.fetch=async url=>({ok:true,json:async()=>url.includes('/summary/')?{type:'standard',originalimage:{source:flag.imageinfo[0].url}}:{query:{pages:{one:flag}}}});
  await context.setPhoto('Barcelona');
  assert.equal(elements.get('photo').src,'./city-fallback.svg');
  assert.equal(elements.get('photo').alt,'Generic city illustration');
  assert.equal(elements.get('credit').textContent,'City illustration · no city photograph available');
  context.fetch=async()=>{throw Error('offline');};
  await context.setPhoto('London');assert.equal(elements.get('photo').src,'./city-fallback.svg');
  console.log('City-photo regression passed: real Luxembourg photo, exact flag, bitmap flags, artwork, missing evidence, attribution, cache and fallback');
})().catch(error=>{console.error(error);process.exitCode=1;});
