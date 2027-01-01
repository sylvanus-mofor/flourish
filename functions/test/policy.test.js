const assert = require('node:assert/strict');
const test = require('node:test');
const {entitlement, oneTimeEntitlement, sponsoredGrant, profile, photoUrl, photoChoice, stableHash, commentId} = require('../policy');

test('comment ids are the 64 character hash of a commenter', () => {
  const id = stableHash('post:user');
  assert.equal(commentId(id), id);
  for (const value of [undefined, 'user', id.toUpperCase(), `${id}0`, id.slice(1)]) {
    assert.throws(() => commentId(value), {code: 'invalid-argument'});
  }
});

test('profile photo choices accept only small JPEG uploads', () => {
  const jpeg = `data:image/jpeg;base64,${Buffer.from([0xFF, 0xD8, 0xFF, 0xE0, 0, 1]).toString('base64')}`;
  assert.deepEqual(photoChoice(undefined), {kind: 'none'});
  assert.deepEqual(photoChoice('account'), {kind: 'account'});
  assert.deepEqual(photoChoice(jpeg), {kind: 'upload', photo: jpeg});
  const png = `data:image/png;base64,${Buffer.from([0x89, 0x50, 0x4E, 0x47]).toString('base64')}`;
  const fake = `data:image/jpeg;base64,${Buffer.from('not a jpeg').toString('base64')}`;
  const huge = `data:image/jpeg;base64,${'A'.repeat(12_000)}`;
  for (const value of [png, fake, huge, 7, 'https://example.test/a.png']) {
    assert.throws(() => photoChoice(value), {code: 'invalid-argument'});
  }
});

test('only plain HTTPS profile photo URLs are shared', () => {
  assert.equal(photoUrl('https://lh3.googleusercontent.com/a/photo=s96'), 'https://lh3.googleusercontent.com/a/photo=s96');
  for (const value of ['http://example.test/a.png', 'https://user:pw@example.test/a.png', 'javascript:alert(1)', '', null]) {
    assert.equal(photoUrl(value), '');
  }
});

test('locations are empty by default and never include a town without a country', () => {
  assert.deepEqual(profile({alias: 'Sarah M.', city: '', country: ''}), {alias: 'Sarah M.', city: '', country: ''});
  assert.throws(() => profile({alias: 'Sarah M.', city: 'Kingston', country: ''}), {code: 'invalid-argument'});
  assert.throws(() => profile({alias: 'Sarah Moore', city: '', country: ''}), {code: 'invalid-argument'});
});

test('only the correct account and a live subscription grant Supporter', () => {
  const now = Date.parse('2026-02-01');
  const purchase = {
    externalAccountIdentifiers: {obfuscatedExternalAccountId: stableHash('alice')},
    subscriptionState: 'SUBSCRIPTION_STATE_CANCELED',
    lineItems: [{productId: 'flourish_plus', expiryTime: '2026-03-01T00:00:00Z'}],
    acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING'
  };
  assert.deepEqual(entitlement(purchase, 'alice', now), {expires: Date.parse('2026-03-01'), acknowledge: true});
  assert.deepEqual(entitlement({...purchase, subscriptionState: 'SUBSCRIPTION_STATE_ON_HOLD'}, 'alice', now), {expires: 0, acknowledge: false});
  assert.deepEqual(entitlement(purchase, 'alice', Date.parse('2026-04-01')), {expires: 0, acknowledge: false});
  assert.throws(() => entitlement(purchase, 'bob', now), {code: 'permission-denied'});
});

test('one-time gift verification checks ownership and consumption state', () => {
  const purchase = {
    obfuscatedExternalAccountId: stableHash('alice'),
    purchaseState: 0,
    consumptionState: 0
  };
  assert.deepEqual(oneTimeEntitlement(purchase, 'alice'), {valid: true, consume: true});
  assert.deepEqual(oneTimeEntitlement({...purchase, consumptionState: 1}, 'alice'), {valid: true, consume: false});
  assert.deepEqual(oneTimeEntitlement({...purchase, purchaseState: 1}, 'alice'), {valid: false, consume: false});
  assert.throws(() => oneTimeEntitlement(purchase, 'bob'), {code: 'permission-denied'});
  assert.throws(() => oneTimeEntitlement(purchase, null), {code: 'permission-denied'});
  assert.deepEqual(oneTimeEntitlement({purchaseState: 0, consumptionState: 0}, null), {valid: true, consume: true});
});

test('sponsored months enforce active status and 90-day cooldown', () => {
  const now = Date.parse('2026-06-01');
  const granted = sponsoredGrant(null, null, now);
  assert.equal(granted.source, 'sponsored');
  assert.equal(granted.expires, now + 30 * 24 * 60 * 60 * 1000);
  assert.throws(() => sponsoredGrant({expires: now + 1000, checkUntil: now + 1000}, null, now), {code: 'failed-precondition'});
  assert.throws(() => sponsoredGrant(null, now - 10 * 24 * 60 * 60 * 1000, now), {code: 'failed-precondition'});
  assert.equal(sponsoredGrant(null, now - 91 * 24 * 60 * 60 * 1000, now).source, 'sponsored');
});
