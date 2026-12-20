const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const root=path.join(__dirname,'../../main/resources/display'),elements=new Map();
const element=()=>({textContent:'',hidden:true,title:'',dataset:{},classList:{add(){},remove(){},toggle(){}},replaceChildren(){},append(){}});
const noop=()=>{};
const context={URLSearchParams,Date,Math,Number,location:{search:''},setInterval:noop,initializeLayout:noop,initializeRadar:noop,initializeHistory:noop,airlineHeader:noop,clearPhoto:noop,setPhoto:noop,radar:noop,document:{body:{classList:{add(){},remove(){},contains(){return false;}}},createElement:element,getElementById(id){if(!elements.has(id))elements.set(id,element());return elements.get(id);}}};
vm.createContext(context);vm.runInContext(fs.readFileSync(path.join(root,'traffic.js'),'utf8'),context);
vm.runInContext(fs.readFileSync(path.join(root,'app.js'),'utf8').replace(/^import .*;\n/gm,'').replace(/refresh\(\);\s*$/,''),context);
const p={hex:'abc123',flight:'TEST123',registration:'EI-TEST',distanceKm:1,lat:53.417,lon:-6.148,altitudeFeet:1500,routeStatus:'not-found',emergency:'none',squawk:'3502',events:[]};
for(const [code,meaning] of [['7700','General emergency'],['7600','Radio-communication failure'],['7500','Unlawful interference']]){
 context.render([{...p,squawk:code}]);
 assert.equal(elements.get('emergency-banner').hidden,false);
 assert.match(elements.get('emergency-title').textContent,new RegExp(code));
 assert.match(elements.get('emergency-trigger').textContent,new RegExp(meaning));
 assert.equal(elements.get('emergency-aircraft').textContent,'TEST123 · EI-TEST');
 assert.match(elements.get('emergency-state').textContent,/Currently reported/);
}
const earlier={...p,signals:{codes:['7700'],statuses:['general'],emergencyFirstAt:1797600000000,emergencyLastAt:1797600010000}};
context.render([earlier]);assert.match(elements.get('emergency-title').textContent,/Earlier emergency signal.*7700/);
assert.match(elements.get('emergency-state').textContent,/Current squawk: 3502.*no current emergency/);
assert.equal(context.emergencyAlert({...earlier,emergency:'minfuel'}).active,false,'A current advisory must not reactivate an earlier emergency');
context.render([{...p,emergency:'general'}]);assert.match(elements.get('emergency-title').textContent,/Current squawk 3502/);assert.match(elements.get('emergency-trigger').textContent,/status “general”/);
for(const squawk of ['7474','7522','7634','7722','7723','7752','3502']){context.render([{...p,squawk}]);assert.equal(elements.get('emergency-banner').hidden,true,squawk);}
context.render([{...p,events:[{kind:'possible-diversion',label:'Possible diversion'}]}]);assert.equal(elements.get('emergency-banner').hidden,true);
for(const emergency of ['lifeguard','minfuel']) assert.equal(context.emergencyAlert({...p,emergency}).urgent,false,'Advisories must not become red emergencies');
context.render([p,{...p,hex:'farther',flight:'OTHER1',distanceKm:5,squawk:'7600'}]);assert.equal(elements.get('emergency-banner').hidden,true);assert.match(elements.get('nearby-event').textContent,/OTHER1.*7600.*Radio-communication failure/);
context.render([{...p,squawk:'7700'}]);context.offline();assert.equal(elements.get('emergency-banner').hidden,true);assert.equal(elements.get('emergency-title').textContent,'');
context.render([earlier]);context.render([]);assert.equal(elements.get('emergency-banner').hidden,true);
console.log('Emergency banner checks passed: exact codes, status triggers, earlier signals, ordinary 7xxx, amber advisories, nearby identity, handover and outage');
