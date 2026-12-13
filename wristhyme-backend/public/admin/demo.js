/* SPDX-License-Identifier: AGPL-3.0-or-later; Wristhyme contributors. */
/* This adapter has NO network writes or real authentication bypass. */
'use strict';
if(document.documentElement.dataset.demo==='true'){
 const emptyStats={retained:0,today_active:0,online:0};let signed=false;
 const sources=['qq','netease','kugou','kuwo','migu','soda','bilibili','apple','fivesing','jamendo','joox','qianqian'].map(id=>({id,name:id,backend:id,plugin:'',enabled:1,builtin:1}));
 const catalog={plugins:[],sources,bans:[],audit:[],default_plugin:'',effective_default_plugin:''};
 const releases={files:[],feeds:{}};let maintenance={enabled:false,message:'Service under maintenance',retry_after:300,paths:[]};
 const uid=()=>crypto.randomUUID().replaceAll('-',''),clone=data=>structuredClone(data);
 function audit(action,target){catalog.audit.unshift({id:catalog.audit.length+1,at:Math.floor(Date.now()/1000),action,target:target||'',detail:'Browser-only demo'});catalog.audit=catalog.audit.slice(0,100)}
 async function request(path,body){const key=path.split('?')[0];if(key==='login'){signed=true;return {csrf:'demo-memory-only',username:'demo'}}if(key==='session'){if(!signed)throw Error('请登录管理后台');return {csrf:'demo-memory-only',username:'demo'}}if(!signed)throw Error('请登录管理后台');if(key==='logout'){signed=false;return {ok:true}}if(key==='dashboard')return {stats:{device:emptyStats,legacy_ip:emptyStats},devices:[],page:1};if(key==='catalog')return clone(catalog);if(key==='releases'&&body===undefined)return clone(releases);if(key==='maintenance'){if(body)maintenance=clone(body);return clone(maintenance)}
 if(key==='source'){const row=catalog.sources.find(r=>r.id===body.id);if(row)Object.assign(row,body);else catalog.sources.push({...body,id:'custom_'+uid().slice(0,12),builtin:0})}
 else if(key==='source/delete')catalog.sources=catalog.sources.filter(r=>r.builtin||r.id!==body.id);
 else if(key==='plugin'){Object.assign(catalog.plugins.find(r=>r.id===body.id)||{},body)}
 else if(key==='default-plugin'){catalog.default_plugin=body.id;catalog.effective_default_plugin=body.id}
 else if(key==='import'){if(body.method==='github')throw Error('示例后台不连接GitHub，请使用本地文件演示');const raw=Uint8Array.from(atob(body.content_base64),c=>c.charCodeAt(0));const sha=[...new Uint8Array(await crypto.subtle.digest('SHA-256',raw))].map(v=>v.toString(16).padStart(2,'0')).join('');if(body.sha256&&body.sha256.toLowerCase()!==sha)throw Error('SHA256校验不一致');const old=catalog.plugins.find(r=>r.id===sha.slice(0,16));if(!old)catalog.plugins.push({id:sha.slice(0,16),name:body.filename,sha256:sha,version:'demo',managed:1,enabled:0,origin:'local demo'});audit('plugin_import',body.filename);return {id:sha.slice(0,16),sha256:sha,duplicate:!!old,enabled:false}}
 else if(key==='ban')catalog.bans.push({...body,id:uid().slice(0,16),created:Date.now()/1000,expires:body.hours?Date.now()/1000+body.hours*3600:0});
 else if(key==='unban')catalog.bans=catalog.bans.filter(r=>r.id!==body.id);
 else if(key==='releases/delete'){if(Object.values(releases.feeds).some(r=>r.url.endsWith('/'+body.filename)))throw Error('Cannot delete a published artifact');releases.files=releases.files.filter(r=>r.filename!==body.filename)}
 else if(key==='releases/publish'){const file=releases.files.find(r=>r.filename===body.filename);if(!file)throw Error('Select a file');if(!/^\d+\.\d+\.\d+$/.test(body.versionName)||body.versionCode<1)throw Error('Invalid release version');if(releases.feeds[body.channel]&&body.versionCode<=releases.feeds[body.channel].versionCode)throw Error('versionCode must increase');if(['phone','watch'].includes(body.channel)&&body.filename!==(body.channel==='phone'?'Wristhyme-Phone':'Wristhyme')+'-'+body.versionName+'.apk')throw Error('Android filename does not match version/channel');if(body.channel==='ios'&&!body.filename.toLowerCase().endsWith('.ipa'))throw Error('iOS requires IPA');releases.feeds[body.channel]={...body,url:file.url,sha256:file.sha256}}
 else if(key==='password'){signed=false;return {ok:true,relogin:true}}
 else if(key!=='forget')throw Error('Unsupported demo action');audit(key,body?.id||body?.filename);return {ok:true}}
 window.DemoAdmin={request,async upload(file,expected){const duplicate=releases.files.find(r=>r.filename===file.name);if(duplicate)throw Error('Filename already exists');if(!/^[A-Za-z0-9][A-Za-z0-9_.-]{0,159}\.(apk|ipa|zip|exe|msi|dmg|deb|rpm|appimage)$/i.test(file.name))throw Error('Invalid artifact filename');releases.files.unshift({filename:file.name,size:file.size,sha256:expected||'demo-not-validated',uploaded_at:Date.now()/1000,url:'/downloads/'+file.name});audit('release_upload',file.name);return {ok:true,demo:true}}};
 document.getElementById('login-password').removeAttribute('minlength');document.getElementById('login-password').autocomplete='off';
 const banner=document.createElement('div');banner.className='demo-banner';banner.textContent='示例后台 · 任意密码可进入 · 所有数据仅在本页内模拟，不上传服务器';document.body.prepend(banner);
}
