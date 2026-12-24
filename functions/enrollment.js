'use strict';
// Provision both lists with Admin SDK only. No implicit wildcard domains.
async function enrolled(user, db) {
  if (!user || user.emailVerified !== true || !user.email || user.disabled) return false;
  const email = user.email.toLowerCase();
  if (!/^[^@/\s]+@[a-z0-9.-]+\.[a-z]{2,}$/.test(email)) return false;
  const domain = email.split('@')[1];
  const [policy, student] = await Promise.all([
    db.doc('campusDomains/' + domain).get(), db.doc('campusRoster/' + email).get()
  ]);
  return policy.get('enabled') === true && student.get('active') === true &&
    student.get('role') === 'student' && (!student.get('uid') || student.get('uid') === user.uid);
}
module.exports = { enrolled };
