(() => {
 const form=document.getElementById('object-form'),dialog=document.getElementById('object-save-dialog');
 const type=form.elements.type, fields=document.getElementById('lifeline-fields');
 const lifeline=form.elements.lifeline_type, component=form.elements.lifeline_component;
 const options=Array.from(component.options).map(o=>o.cloneNode(true));
 const initialSuggested=component.selectedOptions[0]?.dataset.symbol;
 let manualSymbol=Boolean(type.dataset.existingType) &&
   form.elements.symbolTableId.value+form.elements.symbolTableCode.value!==initialSuggested, applyingSymbol=false;
 const symbolHost=form.querySelector('[data-symbol-picker]');
 symbolHost.addEventListener('change',()=>{if(!applyingSymbol)manualSymbol=true;});
 symbolHost.addEventListener('click',event=>{if(event.target.closest('button'))manualSymbol=true;});
 function suggestSymbol(){
   if(manualSymbol || type.value!=='LIFELINE')return;
   const symbol=component.selectedOptions[0]?.dataset.symbol;
   if(!symbol)return;
   form.elements.symbolTableId.value=symbol[0];form.elements.symbolTableCode.value=symbol[1];
   applyingSymbol=true;aprsSymbolPicker.load(form,'symbolTableId');applyingSymbol=false;
 }
 function components(changed=false){
   const previous=component.value;
   component.replaceChildren(...options.filter(o=>!o.value || o.dataset.lifeline===lifeline.value).map(o=>o.cloneNode(true)));
   component.value=Array.from(component.options).some(o=>o.value===previous)?previous:'';
   if(changed)suggestSymbol();
 }
 function visibility(){const enabled=type.value==='LIFELINE';fields.hidden=!enabled;fields.disabled=!enabled;if(enabled)suggestSymbol();}
 if(type.dataset.existingType==='LIFELINE')Array.from(type.options).forEach(o=>o.disabled=o.value!=='LIFELINE');
 lifeline.addEventListener('change',()=>components(true));component.addEventListener('change',suggestSymbol);
 type.addEventListener('change',visibility);components();visibility();
 let confirmed=false;
 form.addEventListener('submit',event=>{if(!confirmed){event.preventDefault();dialog.showModal();}});
 document.getElementById('object-save-back').addEventListener('click',()=>dialog.close());
 document.getElementById('object-save-confirm').addEventListener('click',()=>{dialog.close();confirmed=true;form.requestSubmit();confirmed=false;});
})();
