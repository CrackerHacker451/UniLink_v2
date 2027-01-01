"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const m = require("../analytics-model");
const id = "6a7325ce-1234-4abc-8def-123456789abc";
test("only fixed event names and random request IDs; no metadata", () => {
  assert.equal(m.validEvent({event: "projects_tab", id}), true);
  for (const value of [
    {event:"search_term", id}, {event:"projects_tab", id, text:"student name"},
    {event:"projects_tab", id, url:"https://example.org"}, {event:"projects_tab", id:"user123"},
    {event:"projects_tab", id, timestamp:123}
  ]) assert.equal(m.validEvent(value), false);
});
test("verified enrollment alone is not adult eligibility or consent", () => {
  const enabled = {enabled:true, retentionApproved:true};
  assert.equal(m.eligible({email:"a@x.edu",nstEmail:"a@x.edu",email_verified:true}), true);
  assert.equal(m.eligible({email:"a@x.edu",nstEmail:"b@x.edu",email_verified:true}), false);
  assert.equal(m.consentAllowed(enabled,{optedIn:true,consentVersion:1}),false);
  assert.equal(m.consentAllowed(enabled,{adultEligible:true}),false);
  assert.equal(m.consentAllowed({enabled:true},{adultEligible:true,optedIn:true,consentVersion:1}),false);
  assert.equal(m.consentAllowed(enabled,{adultEligible:true,optedIn:false,consentVersion:1}),false);
  assert.equal(m.consentAllowed(enabled,{adultEligible:true,optedIn:true,consentVersion:1}),true);
});
test("dedup, daily cap and calendar-week uniqueness", () => {
  const first = m.contribution({}, {}, "app_open", id);
  assert.equal(first.firstDay,true); assert.equal(first.firstWeek,true);
  assert.equal(m.contribution({ids:first.ids,events:first.dayEvents},{events:first.weekEvents},"app_open",id),null);
  const nextDay = m.contribution({}, {events:first.weekEvents},"app_open", id);
  assert.equal(nextDay.firstDay,true); assert.equal(nextDay.firstWeek,false);
  assert.equal(nextDay.firstWeekFeature,false);
  assert.equal(m.contribution({ids:Array(100).fill("x")}, {}, "app_open", id),null);
});
test("server buckets are grouped in IST, week starts Monday", () => {
  assert.deepEqual(m.periods(Date.parse("2027-01-03T18:30:00Z")), {day:"2027-01-04",week:"2027-01-04"});
  assert.deepEqual(m.periods(Date.parse("2027-01-03T18:29:59Z")), {day:"2027-01-03",week:"2026-12-28"});
  assert.equal(m.reportDays(Date.parse("2027-01-03T18:30:00Z"),2)[1],"2027-01-03");
});
test("small cohorts and unknown dimensions are never reported", () => {
  const bucket = {participants:4,events:99,unique:{projects_tab:4},counts:{projects_tab:99}};
  assert.deepEqual(m.sanitizeBucket("today",bucket),{key:"today",participants:null,events:null,features:[]});
  const result = m.sanitizeBucket("week",{participants:10,events:99,
    unique:{projects_tab:5,home_tab:4,secret:9},counts:{projects_tab:13,home_tab:50,secret:99},uid:"hidden"});
  assert.deepEqual(result.features,[{event:"projects_tab",people:5,count:13}]);
  assert.equal(Object.hasOwn(result,"uid"),false);
});
