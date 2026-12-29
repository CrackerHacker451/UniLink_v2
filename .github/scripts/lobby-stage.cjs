// Synthetic Android staging on a disposable GitHub runner only.
const fs = require('node:fs')
const project = 'demo-lobby-ui'
if (process.env.GITHUB_ACTIONS !== 'true') throw Error('CI only')
if (process.argv[2] === 'prepare') {
  const config = JSON.parse(fs.readFileSync('firebase.json','utf8'))
  config.emulators = {auth:{port:9099}, firestore:{port:8080}, storage:{port:9199}, ui:{enabled:false}}
  fs.writeFileSync('firebase.lobby-ci.json',JSON.stringify(config))
  const file = 'app/google-services.json'
  const data = JSON.parse(fs.readFileSync(file, 'utf8'))
  data.project_info.project_id = project
  data.project_info.project_number = '123456789012'
  data.project_info.storage_bucket = project + '.appspot.com'
  delete data.project_info.firebase_url
  for (const c of data.client) {
    c.client_info.mobilesdk_app_id = '1:123456789012:android:1234567890abcdef'
    c.api_key = [{ current_key: 'AIza' + 'a'.repeat(35) }]
    c.oauth_client = [{client_type: 3, client_id: 'demo.apps.googleusercontent.com'}]
    delete c.services
  }
  fs.writeFileSync(file, JSON.stringify(data))
  // Only the temporary debug APK can use the Auth emulator's HTTP endpoint.
  fs.mkdirSync('app/src/debug/res/xml', {recursive:true})
  fs.writeFileSync('app/src/debug/AndroidManifest.xml',
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application android:networkSecurityConfig="@xml/local_emulators"/></manifest>')
  fs.writeFileSync('app/src/debug/res/xml/local_emulators.xml',
    '<network-security-config><domain-config cleartextTrafficPermitted="true"><domain>10.0.2.2</domain></domain-config></network-security-config>')
} else {
  const {FIREBASE_AUTH_EMULATOR_HOST: auth, FIRESTORE_EMULATOR_HOST: db} = process.env
  if (!['localhost:9099','127.0.0.1:9099'].includes(auth) ||
      !['localhost:8080','127.0.0.1:8080'].includes(db)) throw Error('Missing local emulators')
  const admin = require('../../server/node_modules/firebase-admin')
  const app = admin.initializeApp({projectId: project})
  async function seed() {
    const uid = 'fixture'
    const email = 'fixture@example.invalid'
    await app.auth().createUser({uid, email, password:'test-fixture-only', emailVerified:true})
    await app.auth().setCustomUserClaims(uid, {nstEmail:email})
    await app.firestore().doc('users/' + uid).set({
      uid, email, name:'Fixture', username:'fixture', userType:'Student', bio:'Before',
      profileImageUrl:null, uniCoins:0, isPremium:false, isVip:false, isOnline:false, isAdmin:false
    })
    await app.delete()
  }
  seed().catch(e => { console.error(e.code); process.exit(1) })
}
