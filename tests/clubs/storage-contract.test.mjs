import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { ref, uploadBytes, getDownloadURL, getMetadata } from 'firebase/storage';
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
const bucket=(uid,claims={humanVerified:true})=>env.authenticatedContext(uid,claims).storage();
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
