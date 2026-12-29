const assert = require('node:assert/strict');
const {randomUUID} = require('node:crypto');
const test = require('node:test');

const enabled = process.env.FLOURISH_EMULATOR_TEST === '1';
const projectId = 'demo-flourish';
const auth = 'http://127.0.0.1:9099';
const firestore = 'http://127.0.0.1:8080';
const functions = `http://127.0.0.1:5001/${projectId}/us-central1`;

async function post(url, payload, token) {
  const response = await fetch(url, {
    method: 'POST', headers: {'Content-Type': 'application/json', ...(token && {Authorization: `Bearer ${token}`})},
    body: JSON.stringify(payload)
  });
  return response.json();
}

const call = (name, data, token) => post(`${functions}/${name}`, {data}, token);

function readOwnerEmail() {
  const file = require('node:path').join(__dirname, '..', '.env');
  if (!require('node:fs').existsSync(file)) return '';
  return require('node:fs').readFileSync(file, 'utf8').match(/^OWNER_EMAIL=(.+)$/m)?.[1].trim() ?? '';
}
const invoke = async (name, data, token) => {
  const body = await call(name, data, token);
  assert.ok(body.result, `${name}: ${JSON.stringify(body.error)}`);
  return body.result;
};

test('community access, idempotency, moderation and location consent on the emulators', {skip: !enabled}, async () => {
  process.env.FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099';
  process.env.FIRESTORE_EMULATOR_HOST = '127.0.0.1:8080';
  const {initializeApp} = require('firebase-admin/app');
  const {getAuth} = require('firebase-admin/auth');
  const {getFirestore} = require('firebase-admin/firestore');
  initializeApp({projectId});
  const suffix = randomUUID().slice(0, 8);
  const db = getFirestore();
  async function account(label, moderator = false, address = `${label}-${suffix}@example.test`) {
    const email = address;
    const password = 'demo-password';
    const user = await getAuth().createUser({email, password, emailVerified: true});
    if (moderator) await getAuth().setCustomUserClaims(user.uid, {moderator: true});
    const signedIn = await post(`${auth}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`, {
      email, password, returnSecureToken: true
    });
    assert.ok(signedIn.idToken);
    return {uid: user.uid, token: signedIn.idToken, email, password};
  }
  const ownerEmail = readOwnerEmail();
  const [alice, bob, mod, applicant, rejected, owner] = await Promise.all([
    account('alice'), account('bob'), account('mod', true), account('applicant'), account('rejected'),
    ownerEmail ? account('owner', false, ownerEmail) : null
  ]);
  const id = randomUUID();
  const prayer = {id: randomUUID(), kind: 'pray', target: id, text: ''};
  assert.equal((await call('snapshot', {})).error.status, 'UNAUTHENTICATED');
  assert.equal((await call('moderation', {}, alice.token)).error.status, 'PERMISSION_DENIED');
  await invoke('profile', {alias: 'Alice R.', city: '', country: ''}, alice.token);
  await getAuth().updateUser(bob.uid, {photoURL: 'https://example.test/bob.png'});
  const shared = await invoke('profile', {alias: 'Robert M.', city: 'Kingston', country: 'Canada', photo: 'account'}, bob.token);
  assert.equal(shared.photo, 'https://example.test/bob.png');
  await invoke('profile', {alias: 'Casey A.', city: '', country: ''}, applicant.token);
  await invoke('profile', {alias: 'Jordan R.', city: '', country: ''}, rejected.token);

  const jpeg = `data:image/jpeg;base64,${Buffer.from([0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3]).toString('base64')}`;
  const own = {alias: 'Casey A.', city: '', country: ''};
  assert.equal((await call('profile', {...own, photo: jpeg}, applicant.token)).error.status, 'PERMISSION_DENIED');
  assert.equal((await call('profile', {...own, photo: 'account'}, applicant.token)).error.status, 'FAILED_PRECONDITION');
  const moderatorProfile = {alias: 'Morgan T.', city: '', country: ''};
  assert.equal((await call('profile', {...moderatorProfile, photo: jpeg}, mod.token)).error.status, 'PERMISSION_DENIED');
  if (owner) {
    const ownerProfile = {alias: 'Olivia P.', city: '', country: ''};
    assert.equal((await call('profile', {...ownerProfile, photo: 'data:image/png;base64,AAAA'}, owner.token)).error.status, 'INVALID_ARGUMENT');
    const uploaded = await invoke('profile', {...ownerProfile, photo: jpeg}, owner.token);
    assert.equal(uploaded.photo, jpeg);
    assert.ok(uploaded.plusUntil > Date.now());
    assert.equal((await invoke('profile', {...ownerProfile, photo: 'keep'}, owner.token)).photo, jpeg);
    assert.equal((await invoke('profile', ownerProfile, owner.token)).photo, '');
    assert.equal((await invoke('profile', ownerProfile, owner.token)).owner, true);
    assert.equal((await call('feedback', {kind: 'send', text: 'short'}, alice.token)).error.status, 'INVALID_ARGUMENT');
    assert.equal((await call('feedback', {kind: 'send', text: 'The prayer wall is lovely.'})).error.status, 'UNAUTHENTICATED');
    await invoke('feedback', {kind: 'send', text: 'The prayer wall is lovely.'}, alice.token);
    assert.equal((await call('feedback', {kind: 'inbox'}, alice.token)).error.status, 'PERMISSION_DENIED');
    const inbox = (await invoke('feedback', {kind: 'inbox'}, owner.token)).feedback;
    const item = inbox.find(row => row.text === 'The prayer wall is lovely.');
    assert.equal(item.name, 'Alice R.');
    assert.equal((await call('feedback', {kind: 'reply', id: item.id, reply: 'Thank you!'}, alice.token)).error.status, 'PERMISSION_DENIED');
    await invoke('feedback', {kind: 'reply', id: item.id, reply: 'Thank you!'}, owner.token);
    assert.equal((await call('feedback', {kind: 'reply', id: item.id, reply: 'Again'}, owner.token)).error.status, 'FAILED_PRECONDITION');
    const replies = (await invoke('snapshot', {}, alice.token)).notices.filter(row => row.id.startsWith('feedback-'));
    assert.equal(replies.length, 1);
    assert.match(replies[0].message, /Thank you!/);
  }

  assert.deepEqual(await invoke('moderatorApplicationStatus', {}, applicant.token),
    {status: 'Not requested', canApply: true});
  assert.equal((await call('requestModerator', {reason: 'Help the wall.'}, applicant.token)).error.status, 'INVALID_ARGUMENT');
  const reason = 'I can help review requests kindly and consistently.';
  assert.equal((await call('requestModerator', {reason}, applicant.token)).error.status, 'PERMISSION_DENIED');
  const subscribed = Date.now() + 3_600_000;
  await Promise.all([applicant, rejected].map(user =>
    db.collection('plus').doc(user.uid).set({expires: subscribed, checkUntil: subscribed})));
  assert.equal((await invoke('requestModerator', {reason}, applicant.token)).status, 'Pending');
  assert.equal((await call('requestModerator', {reason}, applicant.token)).error.status, 'FAILED_PRECONDITION');
  assert.equal((await call('moderation', {}, applicant.token)).error.status, 'PERMISSION_DENIED');
  const applicationQueue = await invoke('moderation', {}, mod.token);
  assert.equal(applicationQueue.applications.some(row => row.id === applicant.uid && row.reason === reason), true);

  await invoke('requestModerator', {
    reason: 'I would like to help support this prayer community.'
  }, rejected.token);
  await invoke('moderationAction', {kind: 'rejectModerator', id: rejected.uid}, mod.token);
  assert.equal((await invoke('moderatorApplicationStatus', {}, rejected.token)).status, 'Rejected');
  assert.equal((await call('requestModerator', {
    reason: 'I would like to help support this prayer community.'
  }, rejected.token)).error.status, 'FAILED_PRECONDITION');
  await db.collection('moderatorApplications').doc(rejected.uid)
    .update({reviewedAt: Date.now() - 31 * 24 * 60 * 60 * 1000});
  assert.equal((await invoke('moderatorApplicationStatus', {}, rejected.token)).canApply, true);
  await invoke('requestModerator', {reason: 'I would still like to help this community.'}, rejected.token);

  await getAuth().setCustomUserClaims(applicant.uid, {existingRole: 'helper'});
  await db.collection('moderatorApplications').doc(applicant.uid)
    .update({status: 'Approving', reviewedBy: mod.uid});
  assert.equal((await call('moderationAction', {
    kind: 'approveModerator', id: applicant.uid
  }, applicant.token)).error.status, 'PERMISSION_DENIED');
  await invoke('moderationAction', {kind: 'approveModerator', id: applicant.uid}, mod.token);
  const approvedAccount = await getAuth().getUser(applicant.uid);
  assert.deepEqual(approvedAccount.customClaims, {existingRole: 'helper', moderator: true});
  assert.equal((await db.collection('moderatorApplications').doc(applicant.uid).get()).get('status'), 'Approved');
  assert.equal((await invoke('moderatorApplicationStatus', {}, applicant.token)).status, 'Approved');
  assert.equal((await call('moderation', {}, applicant.token)).error.status, 'PERMISSION_DENIED');
  const refreshedApplicant = await post(`${auth}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`, {
    email: applicant.email, password: applicant.password, returnSecureToken: true
  });
  assert.ok(refreshedApplicant.idToken);
  await invoke('moderation', {}, refreshedApplicant.idToken);
  await invoke('moderationAction', {kind: 'approveModerator', id: applicant.uid}, mod.token);
  assert.equal((await call('requestModerator', {reason}, mod.token)).error.status, 'FAILED_PRECONDITION');

  const create = {id, kind: 'post', text: 'Please pray for my family.'};
  assert.equal((await invoke('submit', create, alice.token)).status, 'Awaiting review');
  assert.equal((await invoke('submit', create, alice.token)).status, 'Awaiting review');
  assert.equal((await invoke('snapshot', {}, bob.token)).posts.some(p => p.id === id), false);
  assert.equal((await call('submit', prayer, bob.token)).error.status, 'NOT_FOUND');
  await invoke('moderationAction', {kind: 'publish', id}, mod.token);
  assert.equal((await invoke('snapshot', {}, bob.token)).posts.some(p => p.id === id), true);
  assert.equal((await call('prayerReceipts', {post: id}, bob.token)).error.status, 'PERMISSION_DENIED');
  assert.equal((await call('prayerPeople', {posts: [id]}, bob.token)).error.status, 'PERMISSION_DENIED');
  assert.equal((await invoke('snapshot', {}, bob.token)).posts.find(p => p.id === id).prayerCount, 0);
  await invoke('submit', prayer, bob.token);
  await invoke('submit', {...prayer, id: randomUUID()}, bob.token);
  const counted = (await invoke('snapshot', {}, alice.token)).posts.find(p => p.id === id);
  assert.equal(counted.prayerCount, 1);
  assert.equal(counted.mine, true);
  assert.equal(counted.authorPhoto, '');
  const optedIn = (await invoke('prayerReceipts', {post: id}, alice.token)).receipts;
  assert.deepEqual(optedIn.map(({name, place, photo}) => ({name, place, photo})),
    [{name: 'Robert M.', place: 'Kingston, Canada', photo: 'https://example.test/bob.png'}]);
  await db.collection('plus').doc(mod.uid).set({checkUntil: subscribed, expires: subscribed});
  const supporterView = (await invoke('prayerReceipts', {post: id}, mod.token)).receipts;
  assert.deepEqual(supporterView.map(({name, place}) => ({name, place})), [{name: 'Robert M.', place: ''}]);
  const people = (await invoke('prayerPeople', {posts: [id]}, mod.token)).posts;
  assert.deepEqual(people.map(row => [row.id, row.people.map(person => person.name)]), [[id, ['Robert M.']]]);
  await db.collection('plus').doc(mod.uid).delete();
  await invoke('profile', {alias: 'Robert M.', city: '', country: ''}, bob.token);
  assert.equal((await invoke('prayerReceipts', {post: id}, alice.token)).receipts[0].place, '');
  assert.equal((await invoke('prayerReceipts', {post: id}, alice.token)).receipts[0].photo, '');
  const unprayer = {id: randomUUID(), kind: 'unpray', target: id, text: ''};
  assert.equal((await invoke('submit', unprayer, bob.token)).status, 'Prayer removed');
  await invoke('submit', unprayer, bob.token);
  await invoke('submit', {...unprayer, id: randomUUID()}, bob.token);
  assert.equal((await invoke('snapshot', {}, alice.token)).posts.find(p => p.id === id).prayerCount, 0);
  assert.deepEqual((await invoke('prayerReceipts', {post: id}, alice.token)).receipts, []);
  assert.deepEqual((await invoke('snapshot', {}, bob.token)).prayed, []);
  await invoke('submit', {...prayer, id: randomUUID()}, bob.token);
  assert.equal((await invoke('snapshot', {}, alice.token)).posts.find(p => p.id === id).prayerCount, 1);
  const raw = await fetch(`${firestore}/v1/projects/${projectId}/databases/(default)/documents/posts/${id}`, {
    headers: {Authorization: `Bearer ${bob.token}`}
  });
  assert.equal(raw.status, 403);
  const mentorRequest = randomUUID();
  assert.equal((await call('submit', {id: mentorRequest, kind: 'mentor', text: 'Help with prayer.'}, alice.token)).error.status, 'PERMISSION_DENIED');
  const future = Date.now() + 3_600_000;
  await db.collection('plus').doc(alice.uid).set({checkUntil: future, expires: future});
  await invoke('submit', {id: mentorRequest, kind: 'mentor', text: 'Help with prayer.'}, alice.token);
  const mentor = db.collection('mentors').doc(`mentor-${suffix}`);
  await mentor.set({alias: 'Jamie R.', verified: true, booking: 'https://example.test/booking'});
  await invoke('moderationAction', {kind: 'match', id: mentorRequest, mentor: mentor.id}, mod.token);
  const [match] = (await invoke('snapshot', {}, alice.token)).mentorship;
  assert.equal(match.status, 'Matched with Jamie R.');
  assert.equal(match.booking, 'https://example.test/booking');

  const reported = randomUUID();
  await invoke('submit', {id: reported, kind: 'post', text: 'Please pray for my job.'}, alice.token);
  await invoke('moderationAction', {kind: 'publish', id: reported}, mod.token);
  await invoke('submit', {id: randomUUID(), kind: 'report', target: reported, text: 'Not appropriate.'}, bob.token);
  assert.equal((await call('submit', {id: randomUUID(), kind: 'delete', target: reported}, bob.token)).error.status, 'PERMISSION_DENIED');
  assert.equal((await call('moderationAction', {kind: 'delete', id: reported}, bob.token)).error.status, 'PERMISSION_DENIED');
  await invoke('moderationAction', {kind: 'delete', id: reported}, mod.token);
  assert.equal((await db.collection('posts').doc(reported).get()).exists, false);
  assert.equal((await invoke('moderation', {}, mod.token)).reports.some(row => row.post === reported), false);
  const [notice] = (await invoke('snapshot', {}, bob.token)).notices;
  assert.match(notice.message, /moderator removed a post you reported/);
  assert.deepEqual((await invoke('snapshot', {}, alice.token)).notices, []);
  await invoke('moderationAction', {kind: 'delete', id: reported}, mod.token);
  assert.equal((await invoke('snapshot', {}, bob.token)).notices.length, 1);

  const ownPost = randomUUID();
  await invoke('submit', {id: ownPost, kind: 'post', text: 'Please pray for my health.'}, alice.token);
  await invoke('moderationAction', {kind: 'publish', id: ownPost}, mod.token);
  await invoke('submit', {id: randomUUID(), kind: 'pray', target: ownPost}, bob.token);
  const removal = {id: randomUUID(), kind: 'delete', target: ownPost};
  assert.equal((await invoke('submit', removal, alice.token)).status, 'Deleted');
  assert.equal((await invoke('submit', removal, alice.token)).status, 'Deleted');
  assert.equal((await db.collection('posts').doc(ownPost).get()).exists, false);
  assert.equal((await db.collection('posts').doc(ownPost).collection('prayers').get()).empty, true);
  assert.equal((await invoke('submit', {...removal, id: randomUUID()}, alice.token)).status, 'Deleted');
  assert.equal((await invoke('snapshot', {}, bob.token)).posts.some(p => p.id === ownPost), false);

  const testimony = randomUUID();
  await invoke('submit', {id: testimony, kind: 'testimony', text: 'God healed my family.'}, alice.token);
  assert.equal((await invoke('snapshot', {}, bob.token)).posts.some(p => p.id === testimony), false);
  assert.equal((await call('submit', {id: randomUUID(), kind: 'like', target: testimony}, bob.token)).error.status, 'NOT_FOUND');
  await invoke('moderationAction', {kind: 'publish', id: testimony}, mod.token);
  const like = {id: randomUUID(), kind: 'like', target: testimony};
  assert.equal((await invoke('submit', like, bob.token)).status, 'Liked');
  await invoke('submit', like, bob.token);
  assert.equal((await call('submit', {id: randomUUID(), kind: 'like', target: testimony}, alice.token)).error.status, 'FAILED_PRECONDITION');
  assert.equal((await call('submit', {id: randomUUID(), kind: 'pray', target: testimony}, bob.token)).error.status, 'INVALID_ARGUMENT');
  assert.equal((await call('submit', {id: randomUUID(), kind: 'like', target: id}, bob.token)).error.status, 'INVALID_ARGUMENT');
  const liked = await invoke('snapshot', {}, bob.token);
  const shown = liked.posts.find(p => p.id === testimony);
  assert.deepEqual([shown.kind, shown.likeCount, shown.commentCount, shown.prayerCount], ['testimony', 1, 0, 0]);
  assert.deepEqual(liked.liked, [{id: testimony}]);
  assert.equal(liked.posts.find(p => p.id === id).kind, 'prayer');
  assert.equal((await invoke('prayerPeople', {posts: [testimony]}, alice.token)).posts.length, 0);
  assert.equal((await invoke('submit', {id: randomUUID(), kind: 'unlike', target: testimony}, bob.token)).status, 'Like removed');
  assert.equal((await invoke('snapshot', {}, alice.token)).posts.find(p => p.id === testimony).likeCount, 0);
  await invoke('submit', {id: randomUUID(), kind: 'like', target: testimony}, bob.token);

  assert.equal((await call('testimonyComment', {post: testimony, kind: 'comment', text: 'Amen!'}, bob.token)).error.status, 'PERMISSION_DENIED');
  assert.equal((await call('testimonyComments', {post: testimony}, bob.token)).error.status, 'PERMISSION_DENIED');
  await db.collection('plus').doc(bob.uid).set({expires: subscribed, checkUntil: subscribed});
  const words = {post: testimony, kind: 'comment', text: 'Amen, thank you for sharing.'};
  await invoke('testimonyComment', words, bob.token);
  assert.equal((await call('testimonyComment', {...words, text: 'One more thought.'}, bob.token)).error.status, 'ALREADY_EXISTS');
  assert.equal((await call('testimonyComment', words, alice.token)).error.status, 'FAILED_PRECONDITION');
  const [comment] = (await invoke('testimonyComments', {post: testimony}, bob.token)).comments;
  assert.deepEqual([comment.name, comment.text, comment.mine, comment.reply], ['Robert M.', words.text, true, '']);
  const [seen] = (await invoke('testimonyComments', {post: testimony}, alice.token)).comments;
  assert.deepEqual([seen.id, seen.mine], [comment.id, false]);
  assert.equal((await invoke('snapshot', {}, alice.token)).posts.find(p => p.id === testimony).commentCount, 1);
  const reply = {post: testimony, kind: 'reply', comment: comment.id, text: 'Thank you, friend.'};
  assert.equal((await call('testimonyComment', reply, bob.token)).error.status, 'PERMISSION_DENIED');
  assert.equal((await call('testimonyComment', {...reply, comment: 'abc'}, alice.token)).error.status, 'INVALID_ARGUMENT');
  await invoke('testimonyComment', reply, alice.token);
  assert.equal((await call('testimonyComment', {...reply, text: 'And again.'}, alice.token)).error.status, 'ALREADY_EXISTS');
  assert.equal((await invoke('testimonyComments', {post: testimony}, bob.token)).comments[0].reply, reply.text);
  const complaint = {post: testimony, kind: 'report', comment: comment.id, text: 'Not kind.'};
  assert.equal((await call('testimonyComment', complaint, bob.token)).error.status, 'FAILED_PRECONDITION');
  await invoke('testimonyComment', complaint, alice.token);
  assert.equal((await invoke('moderation', {}, mod.token)).reports
    .some(row => row.comment === comment.id && row.text === words.text), true);
  assert.equal((await call('moderationAction', {kind: 'deleteComment', id: testimony, comment: comment.id}, alice.token)).error.status, 'PERMISSION_DENIED');
  await invoke('moderationAction', {kind: 'deleteComment', id: testimony, comment: comment.id}, mod.token);
  await invoke('moderationAction', {kind: 'deleteComment', id: testimony, comment: comment.id}, mod.token);
  assert.deepEqual((await invoke('testimonyComments', {post: testimony}, alice.token)).comments, []);
  assert.equal((await invoke('snapshot', {}, alice.token)).posts.find(p => p.id === testimony).commentCount, 0);
  assert.equal((await invoke('moderation', {}, mod.token)).reports.some(row => row.comment === comment.id), false);
  await invoke('testimonyComment', words, bob.token);

  await invoke('deleteAccount', {}, bob.token);
  const afterBob = (await db.collection('posts').doc(testimony).get()).data();
  assert.deepEqual([afterBob.likeCount, afterBob.commentCount], [0, 0]);
  assert.equal((await db.collection('posts').doc(testimony).collection('comments').get()).empty, true);
  assert.equal((await db.collection('posts').doc(testimony).collection('likes').get()).empty, true);
  assert.equal((await db.collection('notices').where('reporter', '==', bob.uid).get()).empty, true);
  assert.deepEqual((await invoke('prayerReceipts', {post: id}, alice.token)).receipts, []);
  assert.equal((await call('profile', {alias: 'Robert M.', city: '', country: ''}, bob.token)).error.status, 'UNAUTHENTICATED');
  await invoke('deleteAccount', {}, alice.token);
  await invoke('deleteAccount', {}, rejected.token);
  await invoke('deleteAccount', {}, mod.token);
  if (owner) await invoke('deleteAccount', {}, owner.token);
  assert.equal((await db.collection('moderatorApplications').doc(applicant.uid).get()).get('reviewedBy'), null);
  await invoke('deleteAccount', {}, refreshedApplicant.idToken);
  assert.equal((await db.collection('moderatorApplications').doc(applicant.uid).get()).exists, false);
  assert.equal((await db.collection('moderatorApplicationEvents').where('uid', '==', applicant.uid).get()).empty, true);
  assert.equal((await db.collection('moderatorApplicationEvents').where('uid', '==', rejected.uid).get()).empty, true);
  assert.equal((await db.collection('moderatorApplicationEvents').where('actor', '==', mod.uid).get()).empty, true);
  await mentor.delete();
});
