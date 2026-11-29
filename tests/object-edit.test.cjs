const {test}=require('node:test');
const assert=require('node:assert/strict');
const vm=require('node:vm');
const fs=require('node:fs');
const script=fs.readFileSync(require('node:path').join(__dirname,'../src/main/resources/static/js/object-edit.js'),'utf8');
function editor(existing='', symbol='/;') {
 const control=value=>({value,listeners:{},dataset:{},addEventListener(e,f){this.listeners[e]=f;}});
 const option=(value,lifeline,symbol)=>({value,dataset:{lifeline,symbol},cloneNode(){return option(value,lifeline,symbol);}});
 const type=control(existing||'RESOURCE');type.dataset.existingType=existing;type.options=[option('RESOURCE'),option('LIFELINE')];
 const lifeline=control(existing?'Water Systems':'');
 const component=control(existing?'Wastewater Management':'');
 component.options=[option(''),option('Wastewater Management','Water Systems','/w'),option('Medical Care','Health and Medical','/h')];
 Object.defineProperty(component,'selectedOptions',{get(){return this.options.filter(o=>o.value===this.value);}});
 component.replaceChildren=(...options)=>{component.options=options;};
 const host=control(''),fields={hidden:false,disabled:false},dialog={showModal(){this.open=true;},close(){this.open=false;}};
 const form=control('');form.elements={type,lifeline_type:lifeline,lifeline_component:component,symbolTableId:control(symbol[0]),symbolTableCode:control(symbol[1])};
 form.querySelector=()=>host;form.requestSubmit=()=>{form.submitted=true;};
 const ids={'object-form':form,'object-save-dialog':dialog,'lifeline-fields':fields,'object-save-back':control(''),'object-save-confirm':control('')};
 let loads=0;vm.runInNewContext(script,{document:{getElementById:id=>ids[id]},aprsSymbolPicker:{load(){loads++;}}});
 return {type,lifeline,component,form,host,fields,ids,dialog,loads:()=>loads};
}
test('only lifelines require fields, components follow lifeline and symbols follow choices',()=>{
 const e=editor();assert.equal(e.fields.disabled,true);assert.equal(e.fields.hidden,true);
 e.type.value='LIFELINE';e.type.listeners.change();assert.equal(e.fields.disabled,false);
 e.lifeline.value='Water Systems';e.lifeline.listeners.change();
 assert.deepEqual(e.component.options.map(o=>o.value),['','Wastewater Management']);
 e.component.value='Wastewater Management';e.component.listeners.change();assert.equal(e.form.elements.symbolTableCode.value,'w');
 e.lifeline.value='Health and Medical';e.lifeline.listeners.change();assert.equal(e.component.value,'');
 e.component.value='Medical Care';e.component.listeners.change();assert.equal(e.form.elements.symbolTableCode.value,'h');
 e.type.value='RESOURCE';e.type.listeners.change();assert.equal(e.fields.disabled,true);
});
test('custom symbols survive edits and later component changes; default symbols follow changes',()=>{
 for(const symbol of ['/w','/!']){
  const e=editor('LIFELINE',symbol);assert.equal(e.type.options[0].disabled,true);
  e.lifeline.value='Health and Medical';e.lifeline.listeners.change();e.component.value='Medical Care';e.component.listeners.change();
  assert.equal(e.form.elements.symbolTableCode.value,symbol==='/w'?'h':'!');
 }
 const e=editor();e.type.value='LIFELINE';e.type.listeners.change();e.host.listeners.change();
 e.form.elements.symbolTableCode.value='!';e.lifeline.value='Water Systems';e.lifeline.listeners.change();e.component.value='Wastewater Management';e.component.listeners.change();
 assert.equal(e.form.elements.symbolTableCode.value,'!');
});
test('save is still explicitly confirmed',()=>{
 const e=editor();e.form.listeners.submit({preventDefault(){}});assert.equal(e.dialog.open,true);
 e.ids['object-save-back'].listeners.click();assert.equal(e.form.submitted,undefined);
 e.form.listeners.submit({preventDefault(){}});e.ids['object-save-confirm'].listeners.click();assert.equal(e.form.submitted,true);
});
