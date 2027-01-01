const {createHash} = require('node:crypto');
const {HttpsError} = require('firebase-functions/v2/https');

const packageName = 'app.flourish.prayer';
const product = 'flourish_plus';
const sponsorProduct = 'flourish_sponsor_month';
const supportProduct = 'flourish_support_gift';
const sponsoredDurationMs = 30 * 24 * 60 * 60 * 1000;
const sponsoredClaimCooldownMs = 90 * 24 * 60 * 60 * 1000;
const stableHash = (text) => createHash('sha256').update(text).digest('hex');

function text(value, max, min = 0) {
  if (typeof value !== 'string' || value.trim().length < min || value.trim().length > max ||
      /[\u0000-\u0008\u000B-\u001F\u007F]/u.test(value)) {
    throw new HttpsError('invalid-argument', `Enter between ${min} and ${max} characters.`);
  }
  return value.trim();
}

function postId(value) {
  if (typeof value !== 'string' || !/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(value)) {
    throw new HttpsError('invalid-argument', 'Invalid request ID.');
  }
  return value;
}

function commentId(value) {
  if (typeof value !== 'string' || !/^[0-9a-f]{64}$/.test(value)) {
    throw new HttpsError('invalid-argument', 'Invalid comment ID.');
  }
  return value;
}

function profile(value) {
  const alias = text(value.alias, 34, 4);
  const city = text(value.city, 60);
  const country = text(value.country, 60);
  if (!/^[\p{L}\p{M}][\p{L}\p{M}'’-]* \p{L}\.$/u.test(alias)) {
    throw new HttpsError('invalid-argument', 'Use your first name and last initial, for example Sarah M.');
  }
  if ((city && !country) || [city, country].some(v => v && !/^[\p{L}\p{M} .'’-]+$/u.test(v))) {
    throw new HttpsError('invalid-argument', 'Enter a country when sharing a town or city.');
  }
  return {alias, city, country};
}

function photoUrl(value) {
  if (typeof value !== 'string' || value.length > 500 || !URL.canParse(value)) return '';
  const url = new URL(value);
  return url.protocol === 'https:' && !url.username && !url.password ? url.href : '';
}

const maxUploadedPhotoChars = 12_000;

function uploadedPhoto(value) {
  const valid = typeof value === 'string' && value.length <= maxUploadedPhotoChars &&
    /^data:image\/jpeg;base64,[A-Za-z0-9+/]+={0,2}$/.test(value);
  const bytes = valid ? Buffer.from(value.slice(value.indexOf(',') + 1), 'base64') : Buffer.alloc(0);
  if (bytes.length < 4 || bytes[0] !== 0xFF || bytes[1] !== 0xD8 || bytes[2] !== 0xFF) {
    throw new HttpsError('invalid-argument', 'Choose a smaller JPEG photo.');
  }
  return value;
}

// none: initials, account: the sign-in provider photo, keep: the stored photo, otherwise an uploaded JPEG data URL.
function photoChoice(value) {
  if (value === undefined || value === 'none') return {kind: 'none'};
  if (value === 'account' || value === 'keep') return {kind: value};
  return {kind: 'upload', photo: uploadedPhoto(value)};
}

function entitlement(purchase, uid, now) {
  if (purchase.externalAccountIdentifiers?.obfuscatedExternalAccountId !== stableHash(uid)) {
    throw new HttpsError('permission-denied', 'This Play subscription belongs to a different Flourish account.');
  }
  const eligible = ['SUBSCRIPTION_STATE_ACTIVE', 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD', 'SUBSCRIPTION_STATE_CANCELED'];
  const line = purchase.lineItems?.find(item => item.productId === product);
  const expires = line ? Date.parse(line.expiryTime) : 0;
  return {
    expires: eligible.includes(purchase.subscriptionState) && expires > now ? expires : 0,
    acknowledge: eligible.includes(purchase.subscriptionState) && expires > now &&
      purchase.acknowledgementState === 'ACKNOWLEDGEMENT_STATE_PENDING'
  };
}

// A null uid is a guest: only purchases made without an account id can be redeemed.
function oneTimeEntitlement(purchase, uid) {
  if (purchase.obfuscatedExternalAccountId && (!uid || purchase.obfuscatedExternalAccountId !== stableHash(uid))) {
    throw new HttpsError('permission-denied', 'This Play purchase belongs to a different Flourish account.');
  }
  const purchased = purchase.purchaseState === 0;
  return {
    valid: purchased,
    consume: purchased && purchase.consumptionState === 0
  };
}

function sponsoredGrant(existingPlus, lastClaimedAt, now) {
  const activeUntil = Math.min(existingPlus?.expires ?? 0, existingPlus?.checkUntil ?? 0);
  if (activeUntil > now) {
    throw new HttpsError('failed-precondition', 'You already have active Flourish Supporter access.');
  }
  if (typeof lastClaimedAt === 'number' && now < lastClaimedAt + sponsoredClaimCooldownMs) {
    throw new HttpsError('failed-precondition', 'A sponsored month can be requested once every 90 days.');
  }
  const expires = now + sponsoredDurationMs;
  return {source: 'sponsored', expires, checkUntil: expires};
}

module.exports = {
  text, postId, commentId, profile, photoUrl, photoChoice, entitlement, oneTimeEntitlement, sponsoredGrant,
  stableHash, packageName, product, sponsorProduct, supportProduct, sponsoredClaimCooldownMs
};
