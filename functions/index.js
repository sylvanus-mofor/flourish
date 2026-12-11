const {initializeApp} = require('firebase-admin/app');
const {getAuth} = require('firebase-admin/auth');
const {getFirestore} = require('firebase-admin/firestore');
const {onCall, HttpsError} = require('firebase-functions/v2/https');
const {logger} = require('firebase-functions');
const {GoogleAuth} = require('google-auth-library');
const {
  text, postId, profile, entitlement, oneTimeEntitlement, sponsoredGrant,
  stableHash, packageName, product, sponsorProduct, supportProduct, sponsoredClaimCooldownMs
} = require('./policy');

initializeApp();
const db = getFirestore();
const play = new GoogleAuth({scopes: ['https://www.googleapis.com/auth/androidpublisher']});
const projection = (snap, attrs) => ({id: snap.id, ...Object.fromEntries(attrs.map(key => [key, snap.get(key)]))});
const memberRef = uid => db.collection('members').doc(uid);
const plusRef = uid => db.collection('plus').doc(uid);
const deletionRef = uid => db.collection('deletions').doc(uid);
const moderatorApplicationRef = uid => db.collection('moderatorApplications').doc(uid);
const postRef = id => db.collection('posts').doc(postId(id));
const sponsoredPoolRef = () => db.collection('sponsoredPool').doc('summary');
const sponsoredClaimRef = uid => db.collection('sponsoredClaims').doc(uid);
const moderatorReapplicationCooldown = 30 * 24 * 60 * 60 * 1000;
const options = {region: 'us-central1', maxInstances: 12};

function verified(request) {
  if (!request.auth || request.auth.token.email_verified !== true) {
    throw new HttpsError('unauthenticated', 'A verified email is required.');
  }
  return request.auth.uid;
}

function moderate(request) {
  const uid = verified(request);
  if (request.auth.token.moderator !== true) throw new HttpsError('permission-denied', 'Moderator access required.');
  return uid;
}

function memberView(data, plus, request) {
  return {...data, plusUntil: Math.min(plus?.expires ?? 0, plus?.checkUntil ?? 0),
    moderator: request.auth.token.moderator === true};
}

async function readPlay(token, uid) {
  try {
    const client = await play.getClient();
    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${packageName}` +
      `/purchases/subscriptionsv2/tokens/${encodeURIComponent(token)}`;
    const {data} = await client.request({url, timeout: 10000});
    return entitlement(data, uid, Date.now());
  } catch (e) {
    if (e instanceof HttpsError) throw e;
    const status = e.response?.status;
    if (status === 404 || status === 410) return {expires: 0, acknowledge: false};
    if (status === 400) throw new HttpsError('invalid-argument', 'Google Play did not recognize this purchase.');
    logger.warn('Play verification unavailable', {status});
    throw new HttpsError('unavailable', 'Could not verify the subscription with Google Play.');
  }
}

async function acknowledge(token) {
  try {
    const client = await play.getClient();
    await client.request({
      method: 'POST', timeout: 10000,
      url: `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${packageName}` +
        `/purchases/subscriptions/${product}/tokens/${encodeURIComponent(token)}:acknowledge`,
      data: {}
    });
  } catch (e) {
    logger.warn('Play acknowledgement unavailable', {status: e.response?.status});
    throw new HttpsError('unavailable', 'Could not acknowledge the subscription. Restore your purchase to retry.');
  }
}

async function readOneTimePlay(productId, token, uid) {
  try {
    const client = await play.getClient();
    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${packageName}` +
      `/purchases/products/${encodeURIComponent(productId)}/tokens/${encodeURIComponent(token)}`;
    const {data} = await client.request({url, timeout: 10000});
    return oneTimeEntitlement(data, uid);
  } catch (e) {
    if (e instanceof HttpsError) throw e;
    const status = e.response?.status;
    if (status === 404 || status === 410) return {valid: false, consume: false};
    if (status === 400) throw new HttpsError('invalid-argument', 'Google Play did not recognize this purchase.');
    logger.warn('Play one-time verification unavailable', {status});
    throw new HttpsError('unavailable', 'Could not verify this gift with Google Play.');
  }
}

async function consumeOneTimePlay(productId, token) {
  try {
    const client = await play.getClient();
    await client.request({
      method: 'POST', timeout: 10000,
      url: `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${packageName}` +
        `/purchases/products/${encodeURIComponent(productId)}/tokens/${encodeURIComponent(token)}:consume`,
      data: {}
    });
  } catch (e) {
    logger.warn('Play one-time consumption unavailable', {status: e.response?.status});
    throw new HttpsError('unavailable', 'Could not finalize this gift with Google Play.');
  }
}

async function currentPlus(uid) {
  const ref = plusRef(uid);
  const stored = (await ref.get()).data();
  if (!stored || stored.source === 'sponsored' || stored.checkUntil > Date.now()) return stored;
  if (stored.expires <= 0 || !stored.token || process.env.FUNCTIONS_EMULATOR === 'true') return stored;
  try {
    const {expires} = await readPlay(stored.token, uid);
    const next = {expires, checkUntil: Date.now() + 86_400_000};
    await db.runTransaction(async transaction => {
      if ((await transaction.get(ref)).get('token') === stored.token) transaction.update(ref, next);
    });
    return {...stored, ...next};
  } catch (e) {
    if (!(e instanceof HttpsError) || e.code !== 'unavailable') throw e;
    return stored;
  }
}

exports.profile = onCall(options, async request => {
  const uid = verified(request);
  const member = profile(request.data ?? {});
  try {
    const account = await getAuth().getUser(uid);
    if (account.disabled) throw new HttpsError('permission-denied', 'This account is disabled.');
  } catch (e) {
    if (e.code === 'auth/user-not-found') throw new HttpsError('unauthenticated', 'This account no longer exists.');
    throw e;
  }
  await db.runTransaction(async transaction => {
    if ((await transaction.get(deletionRef(uid))).exists) {
      throw new HttpsError('failed-precondition', 'This account is being deleted.');
    }
    transaction.set(memberRef(uid), member);
  });
  return memberView(member, await currentPlus(uid), request);
});

exports.snapshot = onCall(options, async request => {
  const uid = verified(request);
  const [member, plus, visible, own, mentorship, prayed] = await Promise.all([
    memberRef(uid).get(), currentPlus(uid),
    db.collection('posts').where('status', '==', 'Published').orderBy('created', 'desc').limit(60).get(),
    db.collection('posts').where('owner', '==', uid).orderBy('created', 'desc').limit(60).get(),
    db.collection('mentorship').where('owner', '==', uid).orderBy('created', 'desc').limit(30).get(),
    db.collection('actions').doc(uid).collection('prayed').orderBy('created', 'desc').limit(100).get()
  ]);
  const posts = new Map();
  for (const row of [...visible.docs, ...own.docs]) {
    posts.set(row.id, {...projection(row, ['author', 'text', 'created', 'status']), mine: row.get('owner') === uid});
  }
  return {
    member: member.exists ? memberView(member.data(), plus, request) : null,
    posts: [...posts.values()],
    mentorship: mentorship.docs.map(row => ({
      ...projection(row, ['text', 'created', 'status']),
      booking: Math.min(plus?.expires ?? 0, plus?.checkUntil ?? 0) > Date.now() ? row.get('booking') ?? '' : ''
    })),
    prayed: prayed.docs.map(row => ({id: row.id}))
  };
});

exports.moderatorApplicationStatus = onCall(options, async request => {
  const uid = verified(request);
  const application = await moderatorApplicationRef(uid).get();
  const status = application.exists ? application.get('status') : 'Not requested';
  const reviewedAt = application.get('reviewedAt');
  const canApply = status === 'Not requested' ||
    (status === 'Rejected' && typeof reviewedAt === 'number' &&
      Date.now() >= reviewedAt + moderatorReapplicationCooldown);
  return {status, canApply};
});

exports.requestModerator = onCall(options, async request => {
  const uid = verified(request);
  if (request.auth.token.moderator === true) {
    throw new HttpsError('failed-precondition', 'You are already a moderator.');
  }
  const reason = text(request.data?.reason, 1000, 20);
  const ref = moderatorApplicationRef(uid);
  const event = db.collection('moderatorApplicationEvents').doc();
  const now = Date.now();
  await db.runTransaction(async transaction => {
    const [member, application, deleting] = await Promise.all([
      transaction.get(memberRef(uid)),
      transaction.get(ref),
      transaction.get(deletionRef(uid))
    ]);
    if (deleting.exists) throw new HttpsError('failed-precondition', 'This account is being deleted.');
    if (!member.exists) throw new HttpsError('failed-precondition', 'Set your community name first.');
    const status = application.exists ? application.get('status') : 'Not requested';
    if (status !== 'Not requested' && status !== 'Rejected') {
      throw new HttpsError('failed-precondition', 'A moderator request is already active or approved.');
    }
    const reviewedAt = application.get('reviewedAt');
    if (status === 'Rejected' && typeof reviewedAt === 'number' &&
        now < reviewedAt + moderatorReapplicationCooldown) {
      throw new HttpsError('failed-precondition', 'You can reapply 30 days after a declined request.');
    }
    transaction.set(ref, {
      uid,
      alias: member.get('alias'),
      reason,
      status: 'Pending',
      created: now,
      reviewedBy: null,
      reviewedAt: null
    });
    transaction.create(event, {uid, actor: uid, action: 'submitted', created: now});
  });
  return {status: 'Pending'};
});

exports.submit = onCall(options, async request => {
  const uid = verified(request);
  const {id: rawId, kind, target, text: body} = request.data ?? {};
  const id = postId(rawId);
  if (!['post', 'pray', 'report', 'mentor'].includes(kind)) throw new HttpsError('invalid-argument', 'Unknown action.');
  const value = kind === 'pray' ? '' : text(body, kind === 'report' ? 300 : 1000, 3);
  const account = db.collection('actions').doc(uid);
  const receipt = account.collection('receipts').doc(id);
  const post = postRef(kind === 'report' || kind === 'pray' ? target : id);
  const now = Date.now();
  const day = new Date(now).toISOString().slice(0, 10);
  if (kind === 'mentor') await currentPlus(uid);
  return db.runTransaction(async transaction => {
    const previous = await transaction.get(receipt);
    if (previous.exists) return {status: previous.get('status')};
    const [member, quota] = await Promise.all([transaction.get(memberRef(uid)), transaction.get(account)]);
    const count = quota.get('day') === day ? quota.get('count') : 0;
    if (count >= 40) throw new HttpsError('failed-precondition', 'Daily action limit reached. Try again tomorrow.');
    if (!member.exists) throw new HttpsError('failed-precondition', 'Set your community name first.');
    let status;
    if (kind === 'post') {
      const existing = await transaction.get(post);
      if (existing.exists) throw new HttpsError('invalid-argument', 'That request ID is already in use.');
      status = 'Awaiting review';
      transaction.create(post, {owner: uid, author: member.get('alias'), text: value, created: now, status});
    } else if (kind === 'mentor') {
      const ref = db.collection('mentorship').doc(id);
      const [plus, existing] = await Promise.all([transaction.get(plusRef(uid)), transaction.get(ref)]);
      if (Math.min(plus.get('expires') ?? 0, plus.get('checkUntil') ?? 0) <= now) {
        throw new HttpsError('permission-denied', 'An active subscription is required.');
      }
      if (existing.exists) throw new HttpsError('invalid-argument', 'That request ID is already in use.');
      status = 'Awaiting match';
      transaction.create(ref, {owner: uid, text: value, created: now, status});
    } else {
      const record = await transaction.get(post);
      if (!record.exists || record.get('status') !== 'Published') throw new HttpsError('not-found', 'This request is no longer visible.');
      if (kind === 'pray') {
        if (record.get('owner') === uid) throw new HttpsError('failed-precondition', 'This is your own request.');
        const prayer = post.collection('prayers').doc(uid);
        if (!(await transaction.get(prayer)).exists) {
          transaction.create(prayer, {owner: uid, created: now});
          transaction.set(account.collection('prayed').doc(post.id), {created: now});
        }
        status = 'Prayed';
      } else {
        const report = db.collection('reports').doc(`${post.id}_${uid}`);
        if (!(await transaction.get(report)).exists) {
          transaction.create(report, {owner: uid, post: post.id, reason: value, created: now, resolved: false});
        }
        status = 'Reported';
      }
    }
    transaction.set(account, {day, count: count + 1});
    transaction.create(receipt, {status});
    return {status};
  });
});

exports.prayerReceipts = onCall(options, async request => {
  const uid = verified(request);
  const post = postRef(request.data?.post);
  const record = await post.get();
  if (!record.exists || record.get('owner') !== uid) throw new HttpsError('not-found', 'Request not found.');
  const prayers = await post.collection('prayers').orderBy('created', 'desc').limit(100).get();
  const members = prayers.empty ? [] : await db.getAll(...prayers.docs.map(prayer => memberRef(prayer.id)));
  return {receipts: members.filter(member => member.exists).map(member => {
    const {alias, city, country} = member.data();
    return {id: stableHash(`${post.id}:${member.id}`), name: alias, place: [city, country].filter(Boolean).join(', ')};
  })};
});

exports.verifyPurchase = onCall(options, async request => {
  const uid = verified(request);
  const token = text(request.data?.token, 2048, 8);
  const binding = db.collection('playTokens').doc(stableHash(token));
  const member = await memberRef(uid).get();
  if (!member.exists) throw new HttpsError('failed-precondition', 'Set your community name first.');
  if (process.env.FUNCTIONS_EMULATOR === 'true') throw new HttpsError('failed-precondition', 'Play verification is not available in the emulator.');
  const verifiedPurchase = await readPlay(token, uid);
  if (verifiedPurchase.acknowledge) await acknowledge(token);
  const plus = await db.runTransaction(async transaction => {
    const [bound, existing, active] = await Promise.all([
      transaction.get(binding), transaction.get(plusRef(uid)), transaction.get(memberRef(uid))
    ]);
    if (!active.exists) throw new HttpsError('failed-precondition', 'This account no longer has a community profile.');
    if (bound.exists && bound.get('owner') !== uid) throw new HttpsError('permission-denied', 'Subscription already linked.');
    if (!verifiedPurchase.expires && existing.get('token') !== token) return existing.data();
    const next = {token, expires: verifiedPurchase.expires, checkUntil: Date.now() + 86_400_000};
    transaction.set(binding, {owner: uid});
    transaction.set(plusRef(uid), next);
    return next;
  });
  return memberView(member.data(), plus, request);
});

exports.verifyGift = onCall(options, async request => {
  const uid = verified(request);
  const productId = request.data?.productId;
  if (productId !== sponsorProduct && productId !== supportProduct) {
    throw new HttpsError('invalid-argument', 'Unknown gift product.');
  }
  const token = text(request.data?.token, 2048, 8);
  const binding = db.collection('giftTokens').doc(stableHash(token));
  if (process.env.FUNCTIONS_EMULATOR === 'true') {
    throw new HttpsError('failed-precondition', 'Play verification is not available in the emulator.');
  }
  const verifiedGift = await readOneTimePlay(productId, token, uid);
  if (!verifiedGift.valid) {
    throw new HttpsError('failed-precondition', 'This gift purchase is not active in Google Play.');
  }
  if (verifiedGift.consume) await consumeOneTimePlay(productId, token);
  const now = Date.now();
  return db.runTransaction(async transaction => {
    const [bound, pool] = await Promise.all([transaction.get(binding), transaction.get(sponsoredPoolRef())]);
    const available = pool.exists ? (pool.get('available') ?? 0) : 0;
    const totalSponsored = pool.exists ? (pool.get('totalSponsored') ?? 0) : 0;
    const totalClaimed = pool.exists ? (pool.get('totalClaimed') ?? 0) : 0;
    if (bound.exists) {
      if (bound.get('owner') !== uid) {
        throw new HttpsError('permission-denied', 'Gift already linked to another account.');
      }
      return {ok: true, poolAvailable: available, alreadyRecorded: true};
    }
    transaction.create(binding, {owner: uid, productId, created: now});
    if (productId === sponsorProduct) {
      const nextAvailable = available + 1;
      transaction.set(sponsoredPoolRef(), {
        available: nextAvailable,
        totalSponsored: totalSponsored + 1,
        totalClaimed,
        updated: now
      });
      return {ok: true, poolAvailable: nextAvailable, alreadyRecorded: false};
    }
    return {ok: true, poolAvailable: available, alreadyRecorded: false};
  });
});

exports.sponsoredPoolStatus = onCall(options, async request => {
  const uid = verified(request);
  const [pool, claim, plus] = await Promise.all([
    sponsoredPoolRef().get(),
    sponsoredClaimRef(uid).get(),
    currentPlus(uid)
  ]);
  const available = pool.exists ? (pool.get('available') ?? 0) : 0;
  const now = Date.now();
  const activeUntil = Math.min(plus?.expires ?? 0, plus?.checkUntil ?? 0);
  const lastClaimedAt = claim.exists ? claim.get('lastClaimedAt') : null;
  const cooldownEndsAt = typeof lastClaimedAt === 'number' ? lastClaimedAt + sponsoredClaimCooldownMs : 0;
  const canRequest = available > 0 && activeUntil <= now && now >= cooldownEndsAt;
  return {available, canRequest, cooldownEndsAt};
});

exports.requestSponsoredMonth = onCall(options, async request => {
  const uid = verified(request);
  const now = Date.now();
  const result = await db.runTransaction(async transaction => {
    const [member, pool, plus, claim, deleting] = await Promise.all([
      transaction.get(memberRef(uid)),
      transaction.get(sponsoredPoolRef()),
      transaction.get(plusRef(uid)),
      transaction.get(sponsoredClaimRef(uid)),
      transaction.get(deletionRef(uid))
    ]);
    if (deleting.exists) throw new HttpsError('failed-precondition', 'This account is being deleted.');
    if (!member.exists) throw new HttpsError('failed-precondition', 'Set your community name first.');
    const available = pool.exists ? (pool.get('available') ?? 0) : 0;
    if (available <= 0) {
      throw new HttpsError('failed-precondition', 'No sponsored months are available right now. Please check back soon.');
    }
    const nextPlus = sponsoredGrant(plus.data(), claim.exists ? claim.get('lastClaimedAt') : null, now);
    transaction.set(sponsoredPoolRef(), {
      available: available - 1,
      totalSponsored: pool.get('totalSponsored') ?? available,
      totalClaimed: (pool.get('totalClaimed') ?? 0) + 1,
      updated: now
    });
    transaction.set(plusRef(uid), nextPlus);
    transaction.set(sponsoredClaimRef(uid), {lastClaimedAt: now});
    return {member: member.data(), plus: nextPlus};
  });
  return memberView(result.member, result.plus, request);
});

exports.moderation = onCall(options, async request => {
  moderate(request);
  const [pending, reports, matches, mentors, applications] = await Promise.all([
    db.collection('posts').where('status', '==', 'Awaiting review').orderBy('created').limit(30).get(),
    db.collection('reports').where('resolved', '==', false).orderBy('created').limit(30).get(),
    db.collection('mentorship').where('status', '==', 'Awaiting match').orderBy('created').limit(30).get(),
    db.collection('mentors').where('verified', '==', true).limit(50).get(),
    db.collection('moderatorApplications').where('status', 'in', ['Pending', 'Approving'])
      .orderBy('created').limit(30).get()
  ]);
  const reportPosts = reports.empty ? [] : await db.getAll(...reports.docs.map(row => postRef(row.get('post'))));
  return {
    pending: pending.docs.map(row => projection(row, ['author', 'text'])),
    reports: reports.docs.map((row, i) => ({
      ...projection(row, ['reason', 'post']), text: reportPosts[i].get('text') ?? 'Request unavailable'
    })),
    matches: matches.docs.map(row => projection(row, ['text'])),
    mentors: mentors.docs.map(row => projection(row, ['alias'])),
    applications: applications.docs.map(row => projection(row, ['alias', 'reason', 'status', 'created']))
  };
});

async function approveModeratorApplication(applicantUid, reviewerUid) {
  const ref = moderatorApplicationRef(applicantUid);
  const shouldGrant = await db.runTransaction(async transaction => {
    const application = await transaction.get(ref);
    if (!application.exists) throw new HttpsError('not-found', 'Moderator request not found.');
    const status = application.get('status');
    if (status === 'Approved') return false;
    if (status === 'Rejected') throw new HttpsError('failed-precondition', 'This request was declined.');
    if (status === 'Pending') {
      transaction.update(ref, {status: 'Approving', reviewedBy: reviewerUid});
    } else if (status !== 'Approving') {
      throw new HttpsError('failed-precondition', 'This request is not awaiting approval.');
    }
    return true;
  });
  if (!shouldGrant) return;

  const account = await getAuth().getUser(applicantUid);
  await getAuth().setCustomUserClaims(applicantUid, {
    ...(account.customClaims ?? {}),
    moderator: true
  });

  const event = db.collection('moderatorApplicationEvents').doc();
  await db.runTransaction(async transaction => {
    const application = await transaction.get(ref);
    if (!application.exists) throw new HttpsError('not-found', 'Moderator request not found.');
    if (application.get('status') === 'Approved') return;
    if (application.get('status') !== 'Approving') {
      throw new HttpsError('failed-precondition', 'This request is no longer being approved.');
    }
    const now = Date.now();
    transaction.update(ref, {status: 'Approved', reviewedBy: reviewerUid, reviewedAt: now});
    transaction.create(event, {uid: applicantUid, actor: reviewerUid, action: 'approved', created: now});
  });
}

async function rejectModeratorApplication(applicantUid, reviewerUid) {
  const ref = moderatorApplicationRef(applicantUid);
  const event = db.collection('moderatorApplicationEvents').doc();
  await db.runTransaction(async transaction => {
    const application = await transaction.get(ref);
    if (!application.exists) throw new HttpsError('not-found', 'Moderator request not found.');
    const status = application.get('status');
    if (status === 'Rejected') return;
    if (status !== 'Pending') {
      throw new HttpsError('failed-precondition', 'This request cannot be declined in its current state.');
    }
    const now = Date.now();
    transaction.update(ref, {status: 'Rejected', reviewedBy: reviewerUid, reviewedAt: now});
    transaction.create(event, {uid: applicantUid, actor: reviewerUid, action: 'rejected', created: now});
  });
}

exports.moderationAction = onCall(options, async request => {
  const reviewerUid = moderate(request);
  const {kind, id, mentor} = request.data ?? {};
  if (kind === 'approveModerator' || kind === 'rejectModerator') {
    const applicantUid = text(id, 128, 1);
    if (!/^[A-Za-z0-9_-]+$/.test(applicantUid)) {
      throw new HttpsError('invalid-argument', 'Invalid applicant ID.');
    }
    if (kind === 'approveModerator') await approveModeratorApplication(applicantUid, reviewerUid);
    else await rejectModeratorApplication(applicantUid, reviewerUid);
  } else await db.runTransaction(async transaction => {
    if (kind === 'publish' || kind === 'hide') {
      const ref = postRef(id);
      const post = await transaction.get(ref);
      if (!post.exists || (kind === 'publish' && post.get('status') !== 'Awaiting review')) {
        throw new HttpsError('failed-precondition', 'This request is no longer awaiting moderation.');
      }
      transaction.update(ref, {status: kind === 'publish' ? 'Published' : 'Removed'});
    } else if (kind === 'resolve') {
      const reportId = text(id, 170, 38);
      if (!/^[a-f0-9-]{36}_[A-Za-z0-9_-]+$/.test(reportId)) throw new HttpsError('invalid-argument', 'Invalid report ID.');
      const ref = db.collection('reports').doc(reportId);
      if (!(await transaction.get(ref)).exists) throw new HttpsError('not-found', 'Report not found.');
      transaction.update(ref, {resolved: true});
    } else if (kind === 'match') {
      const mentorId = text(mentor, 128, 1);
      if (!/^[A-Za-z0-9_-]+$/.test(mentorId)) throw new HttpsError('invalid-argument', 'Invalid mentor ID.');
      const ref = db.collection('mentorship').doc(postId(id));
      const [match, candidate] = await Promise.all([transaction.get(ref), transaction.get(db.collection('mentors').doc(mentorId))]);
      if (match.get('status') !== 'Awaiting match' || candidate.get('verified') !== true) {
        throw new HttpsError('failed-precondition', 'Select an available verified mentor.');
      }
      const booking = text(candidate.get('booking'), 500, 10);
      if (!URL.canParse(booking) || new URL(booking).protocol !== 'https:' || new URL(booking).username || new URL(booking).password) {
        throw new HttpsError('failed-precondition', 'This mentor needs an approved HTTPS booking link.');
      }
      transaction.update(ref, {mentor: mentorId, booking, status: `Matched with ${text(candidate.get('alias'), 34, 1)}`});
    } else {
      throw new HttpsError('invalid-argument', 'Unknown moderation action.');
    }
  });
  return {ok: true};
});

exports.deleteAccount = onCall({...options, timeoutSeconds: 120}, async request => {
  const uid = verified(request);
  if (typeof request.auth.token.auth_time !== 'number' || Date.now() / 1000 - request.auth.token.auth_time > 300) {
    throw new HttpsError('failed-precondition', 'Sign out and sign in again before deleting your account.');
  }
  await db.batch().set(deletionRef(uid), {expireAt: new Date(Date.now() + 86_400_000)})
    .delete(memberRef(uid)).delete(moderatorApplicationRef(uid)).delete(sponsoredClaimRef(uid)).commit();
  const [posts, reports, requests, prayers, tokens, giftTokens, applicantEvents, reviewerEvents, reviewedApplications] = await Promise.all([
    db.collection('posts').where('owner', '==', uid).get(),
    db.collection('reports').where('owner', '==', uid).get(),
    db.collection('mentorship').where('owner', '==', uid).get(),
    db.collectionGroup('prayers').where('owner', '==', uid).get(),
    db.collection('playTokens').where('owner', '==', uid).get(),
    db.collection('giftTokens').where('owner', '==', uid).get(),
    db.collection('moderatorApplicationEvents').where('uid', '==', uid).get(),
    db.collection('moderatorApplicationEvents').where('actor', '==', uid).get(),
    db.collection('moderatorApplications').where('reviewedBy', '==', uid).get()
  ]);
  const postReports = await Promise.all(posts.docs.map(post => db.collection('reports').where('post', '==', post.id).get()));
  await Promise.all(posts.docs.map(post => db.recursiveDelete(post.ref)));
  const writer = db.bulkWriter();
  const documents = new Map(
    [...reports.docs, ...postReports.flatMap(result => result.docs), ...requests.docs, ...prayers.docs, ...tokens.docs,
      ...giftTokens.docs, ...applicantEvents.docs, ...reviewerEvents.docs]
      .map(row => [row.ref.path, row.ref])
  );
  const anonymizeReviews = reviewedApplications.docs.map(row => writer.update(row.ref, {reviewedBy: null}));
  const finished = Promise.all([...documents.values()].map(ref => writer.delete(ref)));
  await Promise.all([
    writer.close(), finished, Promise.all(anonymizeReviews),
    db.recursiveDelete(db.collection('actions').doc(uid)), plusRef(uid).delete()
  ]);
  await getAuth().deleteUser(uid);
  return {ok: true};
});
