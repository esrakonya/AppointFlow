import { test, before, after, beforeEach } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, deleteDoc, writeBatch, collection, query, where, getDocs, runTransaction } from 'firebase/firestore';

const OWNER = 'owner1';
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-appointflow',
    firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});
after(() => env.cleanup());
beforeEach(() => env.clearFirestore());

const db = (uid) => (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).firestore();
const seed = (fn) => env.withSecurityRulesDisabled((ctx) => fn(ctx.firestore()));
const block = (id, userId) => ({ ownerId: OWNER, userId, appointmentId: 'a1' });

test('users: only the user can read their own profile', async () => {
  await seed((d) => setDoc(doc(d, 'users/alice'), { role: 'customer' }));
  await assertSucceeds(getDoc(doc(db('alice'), 'users/alice')));
  await assertFails(getDoc(doc(db('bob'), 'users/alice')));
});

test('appointments: only the customer and the owner can read', async () => {
  await seed((d) => setDoc(doc(d, 'appointments/a1'), { userId: 'alice', ownerId: OWNER, customerPhone: '555' }));
  await assertSucceeds(getDoc(doc(db('alice'), 'appointments/a1')));
  await assertSucceeds(getDoc(doc(db(OWNER), 'appointments/a1')));
  await assertFails(getDoc(doc(db('bob'), 'appointments/a1')));
  await assertFails(getDocs(collection(db('bob'), 'appointments')));
  await assertSucceeds(getDocs(query(collection(db('alice'), 'appointments'), where('userId', '==', 'alice'))));
});

test('appointments: cannot be created for someone else', async () => {
  await assertSucceeds(setDoc(doc(db('alice'), 'appointments/a1'), { userId: 'alice', ownerId: OWNER }));
  await assertFails(setDoc(doc(db('bob'), 'appointments/a2'), { userId: 'alice', ownerId: OWNER }));
});

test('bookedSlots: a taken block cannot be booked again', async () => {
  await assertSucceeds(setDoc(doc(db('alice'), `bookedSlots/${OWNER}_20261221_1000`), block(0, 'alice')));
  await assertFails(setDoc(doc(db('bob'), `bookedSlots/${OWNER}_20261221_1000`), block(0, 'bob')));
});

test('bookedSlots: id format and ownership are enforced', async () => {
  await assertFails(setDoc(doc(db('bob'), 'bookedSlots/random-id'), block(0, 'bob')));
  await assertFails(setDoc(doc(db('bob'), `bookedSlots/${OWNER}_20261221_1100`), block(0, 'alice')));
  await assertFails(getDoc(doc(db(null), `bookedSlots/${OWNER}_20261221_1100`)));
});

test('bookedSlots: only the customer or the owner can delete', async () => {
  for (const id of ['1000', '1015']) await seed((d) => setDoc(doc(d, `bookedSlots/${OWNER}_20261221_${id}`), block(0, 'alice')));
  await assertFails(deleteDoc(doc(db('bob'), `bookedSlots/${OWNER}_20261221_1000`)));
  await assertSucceeds(deleteDoc(doc(db('alice'), `bookedSlots/${OWNER}_20261221_1000`)));
  await assertSucceeds(deleteDoc(doc(db(OWNER), `bookedSlots/${OWNER}_20261221_1015`)));
});

test('overlapping booking is rejected as a whole (appointment is not saved)', async () => {
  await seed((d) => setDoc(doc(d, `bookedSlots/${OWNER}_20261221_1030`), block(0, 'alice')));
  const bob = db('bob');
  const b = writeBatch(bob);
  b.set(doc(bob, 'appointments/b1'), { userId: 'bob', ownerId: OWNER });
  b.set(doc(bob, `bookedSlots/${OWNER}_20261221_1015`), block(0, 'bob'));
  b.set(doc(bob, `bookedSlots/${OWNER}_20261221_1030`), block(0, 'bob'));
  await assertFails(b.commit());
  let saved;
  await env.withSecurityRulesDisabled(async (ctx) => {
    saved = await getDoc(doc(ctx.firestore(), 'appointments/b1'));
  });
  if (saved.exists()) throw new Error('appointment must not be saved');
});

test('two concurrent transactions for the same block: exactly one succeeds', async () => {
  const book = (uid) => {
    const userDb = db(uid);
    return runTransaction(userDb, async (tx) => {
    const ref = doc(userDb, `bookedSlots/${OWNER}_20261221_1200`);
    if ((await tx.get(ref)).exists()) throw new Error('taken');
    tx.set(ref, block(0, uid));
    });
  };
  const results = await Promise.allSettled([book('alice'), book('bob')]);
  const ok = results.filter((r) => r.status === 'fulfilled').length;
  if (ok !== 1) throw new Error(`expected exactly 1 success, got ${ok}`);
});
