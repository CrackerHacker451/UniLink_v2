import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { doc, setDoc, updateDoc, getDoc, writeBatch } from 'firebase/firestore';

let env;
const account = uid => env.authenticatedContext(uid, {humanVerified:true}).firestore();
before(async () => {
  env = await initializeTestEnvironment({projectId:'demo-unilink-chat-contract',
    firestore:{rules:readFileSync(new URL('../../firestore.rules', import.meta.url),'utf8')}});
  await env.clearFirestore();
});
after(async()=>{await env?.cleanup()});
const room=(db,id)=>doc(db,'chats',id);
const msg=(db,id)=>doc(db,'chats',id,'messages','m1');

test('first message and chat are created atomically; receiver can mark seen only',async()=>{
  const a=account('alice'), b=account('bob'), c=account('carol');
  const batch=writeBatch(a);
  batch.set(room(a,'alice_bob'),{chatId:'alice_bob',participants:['alice','bob'],isGroup:false});
  batch.set(msg(a,'alice_bob'),{senderId:'alice',receiverId:'bob',messageText:'hello',status:'sent'});
  await assertSucceeds(batch.commit());
  await assertFails(getDoc(msg(c,'alice_bob')));
  await assertFails(updateDoc(msg(b,'alice_bob'),{messageText:'changed'}));
  await assertSucceeds(updateDoc(msg(b,'alice_bob'),{status:'seen'}));
  await assertFails(updateDoc(msg(b,'alice_bob'),{status:'sent'}));
  await assertFails(updateDoc(room(a,'alice_bob'),{participants:['alice','bob','carol']}));
  await assertSucceeds(updateDoc(room(b,'alice_bob'),{participants:['bob','alice']}));
});
