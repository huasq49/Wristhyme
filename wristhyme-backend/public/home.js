/* SPDX-License-Identifier: AGPL-3.0-or-later; Wristhyme contributors. */
'use strict';
const byId=id=>document.getElementById(id);
const origin=location.origin;
byId('api-origin').textContent=origin;
byId('network-label').textContent=location.hostname;
let language='curl',timer;
function codeSample(){return language==='curl'?`curl --fail-with-body \\\n  '${origin}/api/health'`:`const response = await fetch(\n  '${origin}/api/health'\n);\nconst status = await response.json();`}
function showCode(){byId('sample-code').textContent=codeSample();byId('sample').setAttribute('aria-labelledby',language==='curl'?'tab-curl':'tab-js');document.querySelectorAll('[data-language]').forEach(button=>{const active=button.dataset.language===language;button.setAttribute('aria-selected',String(active));button.tabIndex=active?0:-1})}
document.querySelectorAll('[data-language]').forEach(button=>{button.addEventListener('click',()=>{language=button.dataset.language;showCode()});button.addEventListener('keydown',event=>{if(!['ArrowLeft','ArrowRight','Home','End'].includes(event.key))return;event.preventDefault();language=event.key==='Home'?'curl':event.key==='End'?'js':language==='curl'?'js':'curl';showCode();byId(language==='curl'?'tab-curl':'tab-js').focus()})});
showCode();
async function copy(text){try{await navigator.clipboard.writeText(text);byId('toast').textContent='已复制'}catch{byId('toast').textContent='复制失败，请手动选择文本'}byId('toast').hidden=false;clearTimeout(timer);timer=setTimeout(()=>byId('toast').hidden=true,2400)}
byId('copy-origin').addEventListener('click',()=>copy(origin));byId('copy-code').addEventListener('click',()=>copy(codeSample()));
async function json(path){const response=await fetch(path,{signal:AbortSignal.timeout(12000),cache:'no-store',redirect:'error'});if(!response.ok)throw Error(`HTTP ${response.status}`);return response.json()}
async function refresh(){const button=byId('refresh');if(button.disabled)return;button.disabled=true;byId('updated').textContent='正在检查';try{const status=await json('/demo-status.json');const state=byId('health-state');state.dataset.state='ok';state.querySelector('span').textContent='示例配置启用';byId('source-count').textContent=status.sources.length;byId('plugin-count').textContent=status.plugin_count;byId('sources').replaceChildren();for(const source of status.sources){const label=document.createElement('span');label.className='source';label.textContent=source.name;byId('sources').append(label)}byId('service-error').textContent='示例配置展示，公网音乐 API 实际已关闭，不接受调用。';byId('service-error').hidden=false;byId('updated').textContent='部署配置快照'}catch{byId('health-state').dataset.state='error';byId('health-state').querySelector('span').textContent='展示数据不可用';byId('source-count').textContent='--';byId('plugin-count').textContent='--';byId('updated').textContent='检查失败'}finally{button.disabled=false}}
byId('refresh').addEventListener('click',refresh);
refresh();
