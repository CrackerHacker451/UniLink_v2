const test = require('node:test');
const assert = require('node:assert/strict');
const { enrolled } = require('./enrollment');
test('require exact domain, active student, verified identity and matching bound uid', async () => {
  const domain = { enabled:true }, profile = { active:true, role:'student', uid:'s1' };
  const records = { 'campusDomains/example.edu':domain, 'campusRoster/a@example.edu':profile };
  const db = { doc:path=>({get:async()=>({get:k=>records[path]?.[k]})}) };
  const user = {email:'A@example.edu',emailVerified:true,uid:'s1'};
  assert.equal(await enrolled(user, db),true);
  for(const patch of [{emailVerified:false},{email:'a@example.edu.evil'},{email:'b@example.edu'},{uid:'s2'},{disabled:true}])
    assert.equal(await enrolled({...user,...patch}, db),false);
  profile.active=false;
  assert.equal(await enrolled(user,db),false);
  profile.active=true; profile.role='staff';
  assert.equal(await enrolled(user,db),false);
  profile.role='student'; domain.enabled=false;
  assert.equal(await enrolled(user,db),false);
});
