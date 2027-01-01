import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { serverTimestamp, where, limit, collection, getDocs, query, orderBy, limitToLast, endBefore, startAt, Timestamp, doc, setDoc, updateDoc, getDoc, writeBatch } from 'firebase/firestore';

let env;
const account = uid => env.authenticatedContext(uid, {email:uid+'@example.edu',email_verified:true, nstEmail:uid+'@example.edu', humanVerified:true}).firestore();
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
  const duel = {senderId:'alice',receiverId:'bob',type:'duel',messageText:'practice',duelWager:25};
  const invitation = doc(room(a,'alice_bob'),'messages','practice');
  await assertFails(setDoc(invitation,duel));
  await assertSucceeds(setDoc(invitation,{...duel,duelWager:0}));
  await assertFails(updateDoc(invitation,{duelWager:25}));
  await assertFails(getDoc(msg(c,'alice_bob')));
  await assertFails(updateDoc(msg(b,'alice_bob'),{messageText:'changed'}));
  await assertSucceeds(updateDoc(msg(b,'alice_bob'),{status:'seen'}));
  await assertFails(updateDoc(msg(b,'alice_bob'),{status:'sent'}));
  await assertFails(updateDoc(room(a,'alice_bob'),{participants:['alice','bob','carol']}));
  await assertSucceeds(updateDoc(room(b,'alice_bob'),{participants:['bob','alice']}));
});

test('backwards cursors retain tied timestamps and live arrivals without gaps across 205 messages', async () => {
  const db = account('writer');
  const id = 'long-thread';
  await assertSucceeds(setDoc(room(db,id),{participants:['writer','reader'],isGroup:false}));
  const thread = collection(room(db,id),'messages');
  const key = i => String(i).padStart(4,'0');
  const row = i => ({senderId:'writer', receiverId:'reader', messageText:key(i),
    timestamp:Timestamp.fromMillis(1000 + Math.floor(i/4))});
  await env.withSecurityRulesDisabled(async ctx => {
    const seed = ctx.firestore();
    const batch = writeBatch(seed);
    for (let i=0; i<205; i++) batch.set(doc(seed,'chats',id,'messages',key(i)),row(i));
    await batch.commit();
  });
  const ordered = query(thread,orderBy('timestamp'));
  const latest = await assertSucceeds(getDocs(query(ordered,limitToLast(51))));
  let first = latest.docs.at(-50);
  assert.equal(first.id,key(155));
  await assertSucceeds(setDoc(doc(thread,key(205)),row(205)));
  for (const expected of [105,55,5,0]) {
    const page = await assertSucceeds(getDocs(query(ordered,endBefore(first),limitToLast(51))));
    first = page.docs.slice(-50)[0];
    assert.equal(first.id,key(expected));
    assert.equal(page.size > 50, expected > 0);
    const visible = await assertSucceeds(getDocs(query(ordered,startAt(first))));
    assert.deepEqual(visible.docs.map(d=>d.id),Array.from({length:206-expected},(_,i)=>key(expected+i)));
  }
  const other = account('nonmember');
  await assertFails(getDocs(query(collection(room(other,id),'messages'),orderBy('timestamp'),limitToLast(51))));
});

test('recipient acknowledges 505 messages in bounded batches without changing other receipts', async () => {
  const id = 'receipt-history', reader = account('reader');
  await env.withSecurityRulesDisabled(async ctx => {
    const db = ctx.firestore();
    await setDoc(room(db,id),{participants:['sender','reader'],isGroup:false,unreadCounts:{reader:505,sender:1}});
    for(let start=0;start<505;start+=250) {
      const batch = writeBatch(db);
      for(let i=start;i<Math.min(505,start+250);i++) {
        batch.set(doc(room(db,id),'messages',String(i)),{senderId:'sender',receiverId:'reader',messageText:'hi',status:'sent'});
      }
      await batch.commit();
    }
    await setDoc(msg(db,id),{senderId:'reader',receiverId:'sender',messageText:'reply',status:'sent'});
  });
  const pending = query(collection(room(reader,id),'messages'),where('status','==','sent'),where('receiverId','==','reader'),limit(100));
  for (const size of [100,100,100,100,100,5,0]) {
    const page = await assertSucceeds(getDocs(pending));
    assert.equal(page.size,size);
    if (!size) break;
    const batch = writeBatch(reader);
    page.docs.forEach(d => batch.update(d.ref,{status:'seen'}));
    await assertSucceeds(batch.commit());
  }
  await assertSucceeds(updateDoc(room(reader,id),{'unreadCounts.reader':0}));
  assert.equal((await getDoc(msg(reader,id))).data().status,'sent');
  assert.deepEqual((await getDoc(room(reader,id))).data().unreadCounts,{reader:0,sender:1});
});

test('group read changes only the current member badge and never a global seen status', async () => {
  const a=account('one'), b=account('two'), id='group-receipts';
  await assertSucceeds(setDoc(room(a,id),{participants:['one','two','three'],isGroup:true,unreadCounts:{two:1,three:1}}));
  await assertSucceeds(setDoc(msg(a,id),{senderId:'one',receiverId:'two',messageText:'hello',status:'sent'}));
  await assertFails(updateDoc(msg(b,id),{status:'seen'}));
  await assertSucceeds(updateDoc(room(b,id),{'unreadCounts.two':0}));
  assert.equal((await getDoc(room(b,id))).data().unreadCounts.three,1);
});

test('unapproved accounts, peer location edits, forged reports and blocked DMs fail', async()=>{
  const a=account('studentA'), b=account('studentB');
  const profile=db=>doc(db,'users','studentA');
  const report=db=>doc(db,'studentReports','case1');
  const unapproved=env.authenticatedContext('guest',{email_verified:true,email:'guest@example.edu'}).firestore();
  await assertFails(getDoc(profile(unapproved)));
  await assertFails(getDoc(profile(env.authenticatedContext('changed',{email:'new@example.edu',email_verified:true,nstEmail:'old@example.edu'}).firestore())));
  await assertSucceeds(setDoc(profile(a),{uid:'studentA',name:'Student',username:'student_a',email:'studentA@example.edu',userType:'Student',isOnline:false,isVip:false,isPremium:false,profileImageUrl:null,uniCoins:100,createdAt:serverTimestamp()}));
  await assertFails(updateDoc(profile(b),{city:'Fake'}));
  await assertFails(updateDoc(profile(a),{latitude:1}));
  for (const change of [{worldIdVerified:true},{worldIdProof:'fake'},{humanVerified:true},
                        {phoneNumber:'private'},{fcmToken:'private'}]) {
    await assertFails(updateDoc(profile(a),change));
  }
  await assertSucceeds(updateDoc(profile(a),{bio:'Robotics'}));
  const incident={reporter:'studentA',target:'studentB',status:'open',reason:'Spam',createdAt:serverTimestamp()};
  await assertFails(setDoc(report(b),incident));
  await assertSucceeds(setDoc(report(a),incident));
  await assertFails(getDoc(report(b)));
  const reviewer=uid=>env.authenticatedContext(uid,{nstModerator:true,email:uid+'@example.edu',email_verified:true,nstEmail:uid+'@example.edu'}).firestore();
  const mod=reviewer('moderator');
  const page=(db,key,value)=>getDocs(query(collection(db,'studentReports'),where(key,'==',value),limit(21)));
  assert.equal((await assertSucceeds(page(a,'reporter','studentA'))).size,1);
  await assertFails(page(b,'reporter','studentA'));
  await assertFails(page(a,'status','open'));
  await assertFails(page(unapproved,'reporter','guest'));
  assert.equal((await assertSucceeds(page(mod,'status','open'))).size,1);
  const review={status:'reviewing'};
  await assertFails(updateDoc(report(a),review));
  await assertFails(updateDoc(report(reviewer('studentA')),review));
  await assertFails(updateDoc(report(reviewer('studentB')),review));
  await assertFails(updateDoc(report(mod),{...review,reason:'Changed'}));
  await assertFails(updateDoc(report(mod),{status:'closed'}));
  await assertSucceeds(updateDoc(report(mod),review));
  await assertSucceeds(updateDoc(report(mod),{status:'closed'}));
  await assertFails(updateDoc(report(mod),review));
  assert.equal((await getDoc(report(a))).data().status,'closed');
  await assertSucceeds(setDoc(room(a,'dmBlock'),{participants:['studentA','studentB'],isGroup:false}));
  await assertSucceeds(updateDoc(profile(a),{blockedUsers:['studentB']}));
  await assertFails(setDoc(msg(b,'dmBlock'),{senderId:'studentB',receiverId:'studentA',messageText:'hello'}));
});

test('a roster entry alone cannot authorize a human reward claim', async()=>{
  const uid = 'rewardStudent', email = uid+'@example.edu';
  const student = env.authenticatedContext(uid,{email,email_verified:true,nstEmail:email}).firestore();
  const claim = db => doc(db,'day7RewardClaims','sample');
  const data = {uid, cycleId:'example', coins:150, claimedAt:serverTimestamp()};
  await assertFails(setDoc(claim(student),data));
  const verified = account(uid);
  await assertSucceeds(setDoc(claim(verified),data));
  await assertFails(setDoc(claim(verified),data));
});
