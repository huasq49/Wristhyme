// SPDX-License-Identifier: AGPL-3.0-or-later
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const {webcrypto}=require('node:crypto');
const banner={};
let network=0;
const context={window:{},document:{documentElement:{dataset:{demo:'true'}},getElementById:()=>({removeAttribute(){}}),createElement:()=>banner,body:{prepend(){}}},crypto:webcrypto,structuredClone,atob,Uint8Array,Date,Error,fetch(){network++;throw Error('Unexpected network')}};
vm.createContext(context);
vm.runInContext(fs.readFileSync(path.join(__dirname,'../admin/web/demo.js'),'utf8'),context);
(async()=>{
 const api=context.window.DemoAdmin;
 await api.request('login',{username:'any',password:'x'});
 assert.equal((await api.request('session')).username,'demo');
 await api.request('maintenance',{enabled:true,message:'demo',retry_after:300,paths:[]});
 assert.equal((await api.request('maintenance')).enabled,true);
 await api.request('source',{name:'test',backend:'qq',enabled:false});
 assert.equal((await api.request('catalog')).sources.length,13);
 await api.upload({name:'test.exe',size:8},'');
 assert.equal((await api.request('releases')).files.length,1);
 await api.request('logout',{});
 await assert.rejects(()=>api.request('catalog'));
 assert.equal(network,0);
 console.log('Demo login, maintenance, sources and upload passed; network requests: 0');
})().catch(e=>{console.error(e);process.exitCode=1});
