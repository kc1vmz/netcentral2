const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
test('NDJSON discovery omits credentials and save enables transmission',async()=>{
 const nodes=new Map(),calls=[];
 function element(){return {value:'',disabled:false,children:[],handlers:{},dataset:{},textContent:'',append(...v){this.children.push(...v)},replaceChildren(...v){this.children=v},addEventListener(n,f){this.handlers[n]=f},showModal(){this.open=true},close(){this.open=false},querySelectorAll(){return []},querySelector(){return element()}};}
 const get=id=>{if(!nodes.has(id))nodes.set(id,element());return nodes.get(id)};
 const form=get('communication-form');
 form.elements=['type','enabled','transmitEnabled','serverUrl','sourceId','apiKey','passcode','port','baudRate','serialDevice','transmitSpacingMs'].map(name=>Object.assign(element(),{name}));
 for(const field of form.elements)form.elements[field.name]=field;
 form.reset=()=>form.elements.forEach(f=>f.value='');form.serialPortPicker={prepare(){},load(){}};
 const groups=[['NDJSON',['serverUrl','sourceId','apiKey']],['APRS_IS',['passcode','port']],['KISS_TCP',['transmitSpacingMs']],['APRS_IS KISS_TCP',['transmitEnabled']]].map(([types,fields])=>({dataset:{types},querySelectorAll:()=>fields.map(n=>form.elements[n])}));form.querySelectorAll=()=>groups;
 const routeForm=element();routeForm.elements={mode:element()};get('default-route-dialog').querySelector=()=>routeForm;
 class FormData {constructor(f){this.f=f}*[Symbol.iterator](){for(const field of this.f.elements)if(!field.disabled)yield[field.name,field.value]}}
 const context={document:{getElementById:get,querySelectorAll:()=>[],createElement:element},window:{addEventListener(){}},sessionStorage:{getItem(){return null}},setInterval(){},Option:function(text,value){return {text,value}},FormData,
 fetch:async(url,options={})=>{calls.push({url,...options});const data=url.endsWith('/csrf')?{headerName:'X-CSRF',token:'token'}:url.endsWith('/ndjsonFeeds')?[{id:'feed-id',label:'Radio',type:'KISS_TCP',health:'CONNECTED',txEnabled:true}]:[];return {ok:true,text:async()=>JSON.stringify(data),json:async()=>data}}};
 vm.runInNewContext(fs.readFileSync('src/main/resources/static/js/communications.js','utf8'),context);
 await new Promise(resolve=>setImmediate(resolve));get('add-communication').handlers.click();form.elements.type.value='NDJSON';form.elements.type.handlers.change();
 assert.equal(form.elements.apiKey.required,true);assert.equal(form.elements.transmitSpacingMs.disabled,true);assert.equal(form.elements.transmitEnabled.disabled,true);
 form.elements.serverUrl.value='https://radio.example';form.elements.apiKey.value='a'.repeat(43);await get('discover-ndjson').handlers.click();
 const discovery=calls.find(c=>c.url.endsWith('/ndjsonFeeds'));assert.deepEqual(JSON.parse(discovery.body),{serverUrl:'https://radio.example'});assert.equal(discovery.headers['X-CSRF'],'token');assert.equal(form.elements.sourceId.children[1].value,'feed-id');form.elements.sourceId.value='feed-id';
 await form.handlers.submit({preventDefault(){}});
 const saved=JSON.parse(calls.find(c=>c.method==='POST'&&c.url==='/api/v1/communicationInstances').body);assert.equal(saved.transmitEnabled,true);assert.equal(saved.apiKey,'a'.repeat(43));assert.equal(saved.transmitSpacingMs,undefined);assert.equal(form.elements.apiKey.value,'');
 form.elements.type.value='KISS_TCP';form.elements.type.handlers.change();assert.equal(form.elements.apiKey.required,false);assert.equal(form.elements.apiKey.disabled,true);assert.equal(form.elements.transmitSpacingMs.disabled,false);
});
