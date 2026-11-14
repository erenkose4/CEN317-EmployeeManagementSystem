'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');
const dir = path.join(__dirname, '../../main/resources/static');
const row = {id:42,employeeId:10,employeeName:'Elif',leaveType:'ANNUAL',startDate:'2029-05-07',endDate:'2029-05-08',totalDays:2,status:'DRAFT'};
async function open(role, data = [row]) {
  const dom = new JSDOM(fs.readFileSync(path.join(dir,'leaves.html'),'utf8').replace(/<script[^>]*><\/script>/g,''), {runScripts:'outside-only',url:'http://localhost/leaves.html'});
  const w = dom.window; const calls=[];
  const me = {id:role==='employee'?10:20,fullName:'Test',permissions:role==='hr'?['LEAVE_READ_ALL','LEAVE_DECIDE_HR']:role==='manager'?['LEAVE_READ_DEPARTMENT','LEAVE_DECIDE_MANAGER']:[],managedDepartmentId:role==='manager'?1:null};
  w.EmsApi={request:async (url,opts) => { calls.push([url,opts]); if(url==='/api/me')return me;if(url==='/api/me/leave-balance')return {availableDays:5};return data; }};
  w.eval(fs.readFileSync(path.join(dir,'leaves.js'),'utf8'));
  await new Promise(resolve => w.setTimeout(resolve,20));
  return {dom,w,calls};
}
test('employee sees only own scope and own draft actions',async () => {
 const {dom,w}=await open('employee');assert.equal(w.document.querySelector('#scope').options.length,1);
 assert.match(w.document.querySelector('#requests').textContent,/Onaya gönder/);assert.match(w.document.querySelector('#balance').textContent,/5 gün/);dom.window.close();
});
test('external text is rendered as text rather than HTML',async () => {
 const {dom,w}=await open('employee',[{...row,reason:'<img src=x onerror=alert(1)>',employeeName:'<script>bad()</script>'}]);
 assert.equal(w.document.querySelector('#requests img'),null);assert.equal(w.document.querySelector('#requests script'),null);
 assert.match(w.document.querySelector('#requests').textContent,/<img/);dom.window.close();
});
test('manager department scope includes only manager stage decision buttons',async () => {
 const {dom,w,calls}=await open('manager',[{...row,status:'PENDING_MANAGER_APPROVAL'}]);
 const scope=w.document.querySelector('#scope');scope.value='department';scope.dispatchEvent(new w.Event('change'));
 await new Promise(resolve=>w.setTimeout(resolve,10));assert.ok(calls.some(c=>c[0]==='/api/departments/1/leave-requests'));
 assert.match(w.document.querySelector('#requests').textContent,/Onayla/);dom.window.close();
});
test('HR can decide HR stage but cannot decide own request',async () => {
 const {dom,w}=await open('hr',[{...row,status:'PENDING_HR_APPROVAL'},{...row,id:43,employeeId:20,status:'PENDING_HR_APPROVAL'}]);
 assert.equal([...w.document.querySelectorAll('#requests button')].filter(b=>b.textContent==='Onayla').length,1);dom.window.close();
});
test('status filter shows matching requests only',async () => {
 const {dom,w}=await open('employee',[row,{...row,id:43,status:'REJECTED'}]);const filter=w.document.querySelector('#status-filter');
 filter.value='REJECTED';filter.dispatchEvent(new w.Event('change'));assert.equal(w.document.querySelectorAll('article.request').length,1);
 assert.match(w.document.querySelector('#requests').textContent,/#43/);dom.window.close();
});
test('approved past leave has no cancel button',async () => {
 const {dom,w}=await open('employee',[{...row,status:'APPROVED',startDate:'2000-01-01'}]);
 assert.equal(w.document.querySelectorAll('#requests button').length,0);dom.window.close();
});
