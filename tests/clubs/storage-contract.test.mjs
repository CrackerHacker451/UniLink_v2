import assert from "node:assert/strict";
import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { ref, getBytes, deleteObject, uploadBytes, getDownloadURL, getMetadata } from 'firebase/storage';
import { doc, setDoc } from 'firebase/firestore';

let env;
before(async () => {
  env = await initializeTestEnvironment({
    projectId:'demo-unilink-clubs',
    firestore:{rules:readFileSync(new URL('../../firestore.rules', import.meta.url),'utf8')},
    storage:{rules:readFileSync(new URL('../../storage.rules', import.meta.url),'utf8')}
  });
  await env.clearFirestore();
  await env.clearStorage();
  await env.withSecurityRulesDisabled(async c=>{
    const db = c.firestore();
    await setDoc(doc(db,'chats','alice_bob'),{participants:['alice','bob'],isGroup:false});
    await setDoc(doc(db,'projects','project-1'),{ownerId:'alice',members:['alice','bob']});
  });
});
after(async()=>{await env?.cleanup()});
const bucket=(uid,claims={humanVerified:true})=>env.authenticatedContext(uid, {email:uid+'@example.edu',email_verified:true, ...claims, nstEmail:(claims).email || uid+'@example.edu'}).storage();
const bytes=new Uint8Array([255,216,255,217]);
const jpg={contentType:'image/jpeg'};

test('profile upload uses owner path; first-time owner can upload',async()=>{
  const a=bucket('alice',{}), b=bucket('bob');
  await assertSucceeds(uploadBytes(ref(a,'profile_images/alice/avatar.jpg'),bytes,jpg));
  await assertSucceeds(getDownloadURL(ref(a,'profile_images/alice/avatar.jpg')));
  await assertFails(getMetadata(ref(bucket('carol',{}),'profile_images/alice/avatar.jpg')));
  await assertFails(uploadBytes(ref(b,'profile_images/alice/avatar.jpg'),bytes,jpg));
});

test('private chat uploads require membership and image MIME',async()=>{
  const a=bucket('alice'), b=bucket('bob'), c=bucket('carol');
  const path='chat_media/alice_bob/photo.jpg';
  await assertSucceeds(uploadBytes(ref(a,path),bytes,jpg));
  await assertSucceeds(getMetadata(ref(b,path)));
  await assertFails(getMetadata(ref(c,path)));
  await assertFails(uploadBytes(ref(c,'chat_media/alice_bob/other.jpg'),bytes,jpg));
  await assertFails(uploadBytes(ref(a,'chat_media/alice_bob/not-an-image.pdf'),bytes,{contentType:'application/pdf'}));
});

test('new post and project media are scoped to an owner or project member',async()=>{
  const a=bucket('alice'), b=bucket('bob'), c=bucket('carol');
  await assertSucceeds(uploadBytes(ref(a,'post_images/alice/photo.jpg'),bytes,jpg));
  await assertFails(uploadBytes(ref(b,'post_images/alice/photo.jpg'),bytes,jpg));
  await assertSucceeds(uploadBytes(ref(b,'teams/project-1/attachments/bob/photo.jpg'),bytes,jpg));
  await assertFails(uploadBytes(ref(c,'teams/project-1/attachments/carol/photo.jpg'),bytes,jpg));
});

test('team cover persists at the owner path for members only', async () => {
  const path = 'teams/project-1/banner/alice/cover.jpg';
  await assertSucceeds(uploadBytes(ref(bucket('alice'),path),bytes,jpg));
  await assertSucceeds(getDownloadURL(ref(bucket('bob'),path)));
  await assertFails(getDownloadURL(ref(bucket('carol'),path)));
  await assertFails(uploadBytes(ref(bucket('bob'),path),bytes,jpg));
  await assertFails(uploadBytes(ref(bucket('bob'),'teams/project-1/banner/bob/cover.jpg'),bytes,jpg));
});

test('project image reads follow membership and failed uploads can be removed by their owner', async () => {
  const path = 'teams/photos/attachments/alice/12345678-1234-1234-1234-123456789012.jpg';
  const setMembers = members => env.withSecurityRulesDisabled(async ctx => {
    await setDoc(doc(ctx.firestore(),'projects','photos'),{ownerId:'alice',members});
  });
  await setMembers(['alice','bob']);
  const own = ref(bucket('alice'),path);
  await assertSucceeds(uploadBytes(own,bytes,jpg));
  const other = ref(bucket('bob'),path);
  const downloaded = await assertSucceeds(getBytes(other,8*1024*1024));
  assert.deepEqual(new Uint8Array(downloaded), bytes);
  await assertFails(deleteObject(other));
  await setMembers(['alice']);
  await assertFails(getBytes(other));
  await assertSucceeds(deleteObject(own));
  await assert.rejects(getBytes(own), {code:'storage/object-not-found'});
});

test('roster and verification are required even for owner paths', async () => {
  const path = 'post_images/alice/private.jpg';
  for (const claims of [
    {email:'alice@example.edu',email_verified:true},
    {email:'alice@example.edu',email_verified:false,nstEmail:'alice@example.edu'},
    {email:'alice@example.edu',email_verified:true,nstEmail:'other@example.edu'}
  ]) {
    const storage = env.authenticatedContext('alice', claims).storage();
    await assertFails(uploadBytes(ref(storage,path),bytes,jpg));
  }
});

test('member uploads are immutable, validated and scoped to the sender', async () => {
  const a = bucket('alice'), b = bucket('bob');
  const path = 'teams/project-1/attachments/alice/new.jpg';
  await assertFails(uploadBytes(ref(b,path),bytes,jpg));
  await assertFails(uploadBytes(ref(a,path),bytes,{contentType:'application/octet-stream'}));
  await assertSucceeds(uploadBytes(ref(a,path),bytes,jpg));
  await assertFails(uploadBytes(ref(a,path),bytes,jpg));
  await assertFails(uploadBytes(ref(a,'vault_files/alice/notes.pdf'),bytes,jpg));
  await assertFails(uploadBytes(ref(a,'post_images/legacy.jpg'),bytes,jpg));
});
