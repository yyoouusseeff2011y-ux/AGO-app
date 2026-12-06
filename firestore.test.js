const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("posts").get());
  await assertFails(unauthDb.collection("stories").get());
  await assertFails(unauthDb.collection("chats").get());
  await assertFails(unauthDb.collection("calls").get());
  await assertFails(unauthDb.collection("lives").get());
});

test("User profile creation, unique username lock, and PII private isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice.ago").set({
      userId: ALICE_UID,
      username: "alice.ago",
      createdAt: now,
    })
  );

  // Duplicate username create by Bob fails because doc exists and userId != BOB_UID
  await assertFails(
    bobDb.collection("usernames").doc("alice.ago").set({
      userId: BOB_UID,
      username: "alice.ago",
      createdAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      username: "alice.ago",
      bio: "Hello AGO",
      photoBase64: "",
      privateAccount: false,
      online: true,
      followersCount: 0,
      followingCount: 0,
      postsCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost field shadow update rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isVerified: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Private PII doc only accessible by owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("account").set({
      userId: ALICE_UID,
      email: "alice@example.com",
      savedPostIds: [],
      blockedUids: [],
      soundEnabled: true,
      notificationsEnabled: true,
      darkMode: false,
      languageCode: "en",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("private").doc("account").get()
  );

  // Bob cannot hijack Alice's profile
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      fullName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Posts, likes, comments, and stories lifecycle & permissions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("posts").doc("post_1").set({
      authorId: ALICE_UID,
      authorName: "Alice",
      authorUsername: "alice.ago",
      authorPhotoBase64: "",
      mediaType: "PHOTO",
      mediaBase64: "abc123",
      hasChunks: false,
      chunkCount: 0,
      filterName: "Warm Coffee",
      caption: "Morning coffee",
      durationSeconds: 0,
      likesCount: 0,
      commentsCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can like & increment likesCount by 1
  await assertSucceeds(
    bobDb.collection("posts").doc("post_1").collection("likes").doc(BOB_UID).set({
      userId: BOB_UID,
      createdAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("posts").doc("post_1").update({
      likesCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob cannot edit Alice's caption or delete Alice's post
  await assertFails(
    bobDb.collection("posts").doc("post_1").update({
      caption: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("posts").doc("post_1").delete());

  // Story creation and view
  await assertSucceeds(
    aliceDb.collection("stories").doc("story_1").set({
      authorId: ALICE_UID,
      authorName: "Alice",
      authorUsername: "alice.ago",
      authorPhotoBase64: "",
      mediaType: "PHOTO",
      mediaBase64: "storydata",
      hasChunks: false,
      chunkCount: 0,
      filterName: "Bright",
      musicTitle: "",
      musicVolume: 1.0,
      playbackSpeed: 1.0,
      overlayJson: "[]",
      pollQuestion: "",
      pollOptionA: "",
      pollOptionB: "",
      pollVotesA: 0,
      pollVotesB: 0,
      questionPrompt: "",
      highlightTitle: "",
      viewersCount: 0,
      expiresAtMs: Date.now() + 86400000,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("stories").doc("story_1").collection("views").doc(BOB_UID).set({
      viewerId: BOB_UID,
      viewerName: "Bob",
      viewerUsername: "bob.ago",
      viewerPhotoBase64: "",
      reactedHeart: true,
      createdAt: now,
    })
  );
});

test("Chats, calls, and live streams isolation and query alignment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext("charlie_uid_3").firestore();
  const now = new Date(Date.now() - 2000);

  const chatId = `${ALICE_UID}_${BOB_UID}`;
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      chatType: "DIRECT",
      title: "",
      photoBase64: "",
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID, BOB_UID],
      mutedByUids: [],
      lastMessageText: "Hey!",
      lastMessageSenderId: ALICE_UID,
      unreadCounts: { [BOB_UID]: 1 },
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").set({
      chatId,
      memberUids: [ALICE_UID, BOB_UID],
      senderId: ALICE_UID,
      senderName: "Alice",
      senderPhotoBase64: "",
      messageType: "TEXT",
      text: "Hey!",
      createdAt: now,
    })
  );

  // Filtered query matching rule succeeds
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Non-member Charlie is denied reading chat & messages
  await assertFails(charlieDb.collection("chats").doc(chatId).get());
  await assertFails(charlieDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").get());
  await assertFails(charlieDb.collection("chats").get());

  // Call signaling session
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").set({
      callerId: ALICE_UID,
      callerName: "Alice",
      callerPhotoBase64: "",
      participantUids: [ALICE_UID, BOB_UID],
      chatId,
      videoCall: true,
      status: "RINGING",
      offerSdp: "v=0...",
      answerSdp: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "ACTIVE",
      answerSdp: "v=0...",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(charlieDb.collection("calls").doc("call_1").get());

  // Live stream session
  await assertSucceeds(
    aliceDb.collection("lives").doc("live_1").set({
      hostId: ALICE_UID,
      hostName: "Alice",
      hostUsername: "alice.ago",
      hostPhotoBase64: "",
      title: "Morning Coffee Live",
      status: "LIVE",
      viewerCount: 1,
      heartsCount: 0,
      coHostIds: [],
      invitedFriendIds: [BOB_UID],
      offerSdp: "",
      answerSdp: "",
      previewFrameBase64: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("lives").doc("live_1").collection("comments").doc("c1").set({
      authorId: BOB_UID,
      authorName: "Bob",
      authorPhotoBase64: "",
      text: "Awesome stream!",
      createdAt: now,
    })
  );
});
