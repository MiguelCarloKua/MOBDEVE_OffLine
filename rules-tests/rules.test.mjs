import {initializeTestEnvironment as init,assertFails as no,assertSucceeds as yes} from '@firebase/rules-unit-testing';import fs from 'fs';
import {doc,getDoc,setDoc,collection,getDocs,updateDoc,deleteDoc,serverTimestamp as now,Timestamp,writeBatch,query,where,orderBy,limit} from 'firebase/firestore';import {ref,uploadBytes,getBytes,listAll,deleteObject} from 'firebase/storage';
const e=await init({projectId:'demo-off',firestore:{rules:fs.readFileSync('../firestore.rules','utf8'),host:'127.0.0.1',port:8085},storage:{rules:fs.readFileSync('../storage.rules','utf8'),host:'127.0.0.1',port:9195}});
const a=e.authenticatedContext('ana'),b=e.authenticatedContext('ben'),n=e.unauthenticatedContext();
const A=a.firestore(),B=b.firestore(),N=n.firestore(),img=new Uint8Array(10),J={contentType:'image/jpeg'};let good=0,bad=0;
const t=async(name,p)=>{try{await p;good++}catch(x){bad++;console.log('FAIL',name,x.message.slice(0,200))}};
const live=o=>({...o,deleted:false,updatedAt:1700000000000,syncedAt:now()}),grave={deleted:true,updatedAt:1700000000000,syncedAt:now()};
const line={itemId:null,name:'Rice',qty:2,unit:'kg',aisle:'pantry',brand:null,price:11000,paid:null,picked:true,notFound:false,photo:null};
const rows={aisles:live({name:'Bakery',icon:'bakery',position:1}),
 lists:live({name:'Groceries',color:'green',icon:'other',position:0,archived:false,budget:null,sort:'aisle',store:null,shoppingSince:null,createdAt:0}),
 items:live({listId:'groceries',name:'Rice',qty:2.5,unit:'kg',aisle:'pantry',note:null,brand:'x',price:11000,paid:null,photo:'a b.jpg',position:1,state:0,createdAt:5}),
 trips:live({listId:'groceries',listName:'Groceries',store:'Mabini Market',startedAt:1,finishedAt:2,budget:null,total:null,receipt:null,items:[line]}),
 pantry:live({name:'Rice',qty:0,unit:'kg',aisle:'pantry',lowAt:1,expires:20000,photo:null}),
 recipes:live({name:'Adobo',servings:4,method:null,items:[{name:'Rice',qty:1,unit:'kg',aisle:'pantry'}]})};
const wrong={aisles:[{name:''},{name:'x'.repeat(25)},{icon:3},{position:'1'}],
 lists:[{name:''},{name:'x'.repeat(41)},{archived:'no'},{budget:-1},{budget:1.5},{store:'x'.repeat(41)},{shoppingSince:'x'}],
 items:[{name:''},{name:7},{qty:0},{qty:10000},{price:-1},{price:200000000},{paid:'1'},{state:3},{note:'x'.repeat(201)},{photo:'a/b.jpg'},{listId:null}],
 trips:[{items:'x'},{items:Array(301).fill(line)},{finishedAt:null},{total:-5},{receipt:'../x'}],
 pantry:[{qty:-1},{lowAt:null},{expires:'soon'},{name:''}],recipes:[{servings:0},{servings:100},{method:'x'.repeat(4001)},{items:{}}]};
for(const[c,r]of Object.entries(rows)){const at=(db,id='1')=>doc(db,`users/ana/${c}/${id}`);
 await t(c+' saved',yes(setDoc(at(A),r)));await t(c+' changed',yes(setDoc(at(A),{...r,updatedAt:1700000000001})));
 await t(c+' read',yes(getDocs(query(collection(A,`users/ana/${c}`),where('syncedAt','>',Timestamp.fromMillis(0)),orderBy('syncedAt'),limit(300)))));
 await t(c+' others read',no(getDoc(at(B))));await t(c+' others list',no(getDocs(collection(B,`users/ana/${c}`))));await t(c+' others write',no(setDoc(at(B,'2'),r)));await t(c+' others delete',no(deleteDoc(at(B))));
 await t(c+' no login read',no(getDoc(at(N))));await t(c+' no login write',no(setDoc(at(N,'2'),r)));
 await t(c+' unknown field',no(setDoc(at(A),{...r,admin:true})));await t(c+' own syncedAt',no(setDoc(at(A),{...r,syncedAt:Timestamp.fromMillis(1)})));await t(c+' no syncedAt',no(setDoc(at(A),{...r,syncedAt:null})));await t(c+' bad updatedAt',no(setDoc(at(A),{...r,updatedAt:'x'})));
 await t(c+' bad id',no(setDoc(at(A,'a b'),r)));await t(c+' long id',no(setDoc(at(A,'x'.repeat(65)),r)));
 for(const w of wrong[c])await t(c+' wrong '+JSON.stringify(w).slice(0,40),no(setDoc(at(A),{...r,...w})));
 const {name,finishedAt,...missing}=r;await t(c+' missing field',no(setDoc(at(A),missing)));
 await t(c+' tombstone',yes(setDoc(at(A),grave)));await t(c+' tombstone with data',no(setDoc(at(A),{...grave,name:'x'})));await t(c+' deleted by owner',yes(deleteDoc(at(A))))}
const many=writeBatch(A);for(let i=0;i<200;i++)many.set(doc(A,'users/ana/items/m'+i),rows.items);await t('a batch of 200 items',yes(many.commit()));
const mixed=writeBatch(A);mixed.set(doc(A,'users/ana/items/ok'),rows.items);mixed.set(doc(A,'users/ana/items/no'),{...rows.items,qty:-1});await t('one bad row stops its batch',no(mixed.commit()));
await t('unknown collection',no(setDoc(doc(A,'users/ana/other/1'),{x:1})));await t('top level',no(setDoc(doc(A,'things/1'),{x:1})));
// Profile and version 1
const item={itemName:'Milk',quantity:2,imageUri:'x'};
await t('v1 profile',yes(setDoc(doc(A,'users/ana'),{email:'a',createdAt:'2024-01-01 10:00:00',name:null,birthday:null,contactnumber:null,profileURL:null})));
await t('v2 profile',yes(setDoc(doc(A,'users/ana'),{name:'Ana',birthday:'2000-01-01',contact:'1',photo:'me.jpg',updatedAt:5},{merge:true})));await t('migratedAt',yes(setDoc(doc(A,'users/ana'),{migratedAt:5},{merge:true})));
await t('long name',no(updateDoc(doc(A,'users/ana'),{name:'x'.repeat(201)})));await t('photo path',no(updateDoc(doc(A,'users/ana'),{photo:'../ben/x.jpg'})));await t('others profile',no(getDoc(doc(B,'users/ana'))));await t('others change profile',no(setDoc(doc(B,'users/ana'),{name:'x'},{merge:true})));await t('list users',no(getDocs(collection(A,'users'))));
await t('v1 item',yes(setDoc(doc(A,'users/ana/currentList/1'),item)));await t('v1 read',yes(getDocs(collection(A,'users/ana/currentList'))));await t('v1 past',yes(setDoc(doc(A,'users/ana/pastLists/1'),{items:[item]})));await t('v1 limit',no(setDoc(doc(A,'users/ana/currentList/3'),{...item,quantity:500})));
await t('v1 others',no(getDocs(collection(B,'users/ana/currentList'))));await t('v1 others past',no(getDoc(doc(B,'users/ana/pastLists/1'))));await t('v1 delete',yes(deleteDoc(doc(A,'users/ana/currentList/1'))));await t('profile delete',yes(deleteDoc(doc(A,'users/ana'))));
// Pictures
const p=(c,x)=>ref(c.storage(),x);
await t('picture',yes(uploadBytes(p(a,'images/ana/1.jpg'),img,J)));await t('picture read',yes(getBytes(p(a,'images/ana/1.jpg'))));await t('pictures listed',yes(listAll(p(a,'images/ana'))));
await t('others list',no(listAll(p(b,'images/ana'))));await t('others read picture',no(getBytes(p(b,'images/ana/1.jpg'))));await t('no login picture',no(getBytes(p(n,'images/ana/1.jpg'))));await t('others replace',no(uploadBytes(p(b,'images/ana/1.jpg'),img,J)));await t('others delete picture',no(deleteObject(p(b,'images/ana/1.jpg'))));
await t('only images',no(uploadBytes(p(a,'images/ana/2.html'),img,{contentType:'text/html'})));await t('too big',no(uploadBytes(p(a,'images/ana/3.jpg'),new Uint8Array(10*1024*1024),J)));await t('elsewhere',no(uploadBytes(p(a,'other/1.jpg'),img,J)));await t('subfolder',no(uploadBytes(p(a,'images/ana/x/1.jpg'),img,J)));await t('delete picture',yes(deleteObject(p(a,'images/ana/1.jpg'))));
console.log(`${good} passed, ${bad} failed`);await e.cleanup();process.exit(bad?1:0)
