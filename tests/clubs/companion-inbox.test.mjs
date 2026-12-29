import {after,before,test} from 'node:test';
import {readFileSync} from 'node:fs';
import {initializeTestEnvironment,assertSucceeds,assertFails} from '@firebase/rules-unit-testing';
import {doc,setDoc,getDoc,updateDoc,collection,query,where,getDocs,limit,orderBy,serverTimestamp,Timestamp} from 'firebase/firestore';
let env;
before(async()=>{
 env=await initializeTestEnvironment({projectId:'demo-unilink-companion-inbox',
  firestore:{rules:readFileSync(new URL('../../firestore.rules',import.meta.url),'utf8')}});
 await env.clearFirestore();
 await env.withSecurityRulesDisabled(async c=>{
  const db=c.firestore();
  await setDoc(doc(db,'users','alice','notifications','n1'),{notificationId:'n1',senderId:'bob',title:'Hello',isRead:false,timestamp:Timestamp.now()});
  await setDoc(doc(db,'chats','alice_bob'),{chatId:'alice_bob',participants:['alice','bob'],isGroup:false});
  await setDoc(doc(db,'chats','bob_carol'),{chatId:'bob_carol',participants:['bob','carol'],isGroup:false});
 });
});
after(async()=>{await env?.cleanup()});
const db=uid=>env.authenticatedContext(uid, {email:uid+'@example.edu',email_verified:true, nstEmail:uid+'@example.edu'}).firestore();
test('web inbox lists own notifications and only marks own read status',async()=>{
 const a=db('alice'),c=db('carol');
 const n=doc(a,'users','alice','notifications','n1');
 await assertSucceeds(getDocs(query(collection(a,'users','alice','notifications'),orderBy('timestamp','desc'),limit(30))));
 await assertSucceeds(updateDoc(n,{isRead:true}));
 await assertFails(updateDoc(n,{title:'changed'}));
 await assertFails(getDoc(doc(c,'users','alice','notifications','n1')));
 await assertFails(updateDoc(doc(c,'users','alice','notifications','n1'),{isRead:true}));
});
test('web conversation list only queries participant rooms',async()=>{
 const a=db('alice');
 const result=await assertSucceeds(getDocs(query(collection(a,'chats'),where('participants','array-contains','alice'),limit(30))));
 if(result.docs.length!==1||result.docs[0].id!=='alice_bob') throw Error('unexpected chat list');
 await assertFails(getDoc(doc(a,'chats','bob_carol')));
});

test('only administrators may issue release and reward notifications', async () => {
  const admin = env.authenticatedContext('staff', {email:'admin@nl-lobby.app',
    email_verified:true, nstEmail:'admin@nl-lobby.app'}).firestore();
  const send = (client, senderId, type) => setDoc(doc(client,'users','alice','notifications',type), {
    senderId, notificationId:type, type, timestamp:serverTimestamp(), isRead:false
  });
  for (const type of ['reward','system_update']) {
    await assertFails(send(db('bob'),'bob',type));
    await assertSucceeds(send(admin,'staff',type));
  }
  await assertSucceeds(send(db('bob'),'bob','chat'));
});
