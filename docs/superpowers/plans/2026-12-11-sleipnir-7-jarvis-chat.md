# Sleipnir Step 7: Jarvis Chat Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Jarvis tab on `sleipnir_chat` with bubbles, timestamps, a typing indicator, quick replies, a pinned
composer, a mic, and failed sends that stay with a retry. It is the same thread as Telegram.

**Architecture:**
- A pure `ChatController` in `:core` owns the thread state. It does optimistic sends with a `clientId`, merges server
  rows and dedupes them by `id` and `clientId`.
- It persists through a `ChatStore` interface (DataStore in `:app`).
- New rows arrive through Supabase Realtime while the screen is open, with a 15 s poll as the fallback and on
  resume.
- Sends go through `api.chat()` (step 2), which waits for Jarvis's reply.

**Tech Stack:** Kotlin, coroutines, Compose, supabase-kt `realtime-kt` (same BOM 3.2.6), Android `SpeechRecognizer`,
kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (the chat row of the assumptions table; the
`chat` action; Screens: Jarvis). Layout: handoff README §7.

## Global Constraints

- Owner bubbles: `Amber` at 18 % fill, `Amber` 1 dp ring, radius 14/14/4/14. Jarvis bubbles: `#141414` fill,
  radius 14/14/14/4. A timestamp `HH:mm` (Aruba) under each.
- Quick replies, exactly: "Move today's ride", "How's my form?", "Swap to gym", "Plan Sunday's long ride".
- Text is 1–2000 characters after trim. The keyboard's Send action sends.
- The first load is the newest 50 messages. The cache keeps up to 200. Paging further back is not in v1.
- Messages from Telegram (`source 'telegram'`) show a small "via Telegram" caption.
- No emoji in anything the app writes. Jarvis text is already stripped server-side.

## Review Focus

1. **A send that times out on the client while the server finishes:** the retry with the same `clientId` returns the
   stored pair and shows one owner and one Jarvis bubble, not two. Test in Task 1.
2. **A Realtime row arriving before `api.chat()` returns:** the owner row (matched by `clientId`) and the Jarvis row
   (matched by `id`) aren't duplicated when the response lands. Test in Task 1.
3. **App killed with a failed send:** after restart the failed bubble is still there with its retry. Test in
   Task 1 (store round trip).
4. **The typing indicator** shows only while a send is in flight. It clears on success, on failure and on leaving the
   screen. Test in Task 1.
5. **The mic without permission or without a recognizer service:** the mic button is hidden, or asks for
   `RECORD_AUDIO` once. It never crashes. Check by hand.

---

### Task 1: Chat controller

**Files:**
- Create: `core/.../chat/ChatController.kt`, `core/.../chat/ChatStore.kt`
- Test: `test/.../chat/ChatControllerTest.kt`

**Interfaces:**
- Consumes: `ChatMsg`, `ChatExchange`, `HuginnApi.chat`, `HuginnApi.chatSince`, `HuginnOfflineException`.
- Produces:
```kotlin
data class Bubble(val key: String, val mine: Boolean, val text: String, val time: String, val viaTelegram: Boolean,
    val failed: Boolean, val sending: Boolean)
data class ChatState(val bubbles: List<Bubble>, val typing: Boolean, val draft: String, val error: String?)
interface ChatStore { suspend fun load(): List<ChatMsg>; suspend fun save(msgs: List<ChatMsg>) }
class ChatController(api: HuginnApi, store: ChatStore, zone: ZoneId, newId: () -> String, clock: () -> Instant) {
    val state: StateFlow<ChatState>
    suspend fun start()                          // loads the cache, then chatSince(maxId)
    suspend fun send(text: String)
    suspend fun retry(key: String)               // re-sends with the same clientId
    suspend fun merge(rows: List<ChatMsg>)       // from Realtime or a poll
    suspend fun poll()                           // chatSince(maxId) then merge
    fun setDraft(text: String)
    fun leave()                                  // clears typing
    fun latestJarvisLine(): String?              // for Today's Jarvis note
}
```
- Local pending messages use negative ids and `status "sending"`. A failure sets `"failed"`.
- The cache keeps at most 200 messages and the pending/failed ones.
- `Bubble.key` is `"c:<clientId>"` when there is one, else `"i:<id>"`.

- [ ] **Step 1: Write the failing tests** with a fake API and an in-memory store:
  - `send("How's my form?")` shows an owner bubble with `sending` and `typing true`, then 2 bubbles with
    `typing false`;
  - **Review focus 1:** a first `chat()` that throws `HuginnOfflineException` leaves the bubble `failed`;
    `retry(key)` calls `chat` with the same `clientId`, and the result is 2 bubbles;
  - **Review focus 2:** `merge` of the owner row (same `clientId`) and the Jarvis row before `chat()` returns, then
    the return, gives exactly 2 bubbles;
  - **Review focus 3:** a failed message is in `store.save`; a new controller on the same store `start()`s with it,
    still failed;
  - **Review focus 4:** `typing` is false after a failure and after `leave()`;
  - a blank text or one over 2000 characters doesn't call the API and sets `error`;
  - `latestJarvisLine()` gives the newest Jarvis text.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*ChatControllerTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): chat controller with idempotent sends`.

### Task 2: Store, Realtime feed and wiring

**Files:**
- Create: `app/.../chat/DataStoreChatStore.kt`, `app/.../chat/ChatFeed.kt`
- Modify:
  - `gradle/libs.versions.toml` (`supabase-realtime = { module = "io.github.jan-tennert.supabase:realtime-kt" }`);
  - `app/build.gradle.kts`;
  - `app/.../data/SupabaseHuginnApi.kt` (install `Realtime` in `createClient()`; expose
    `fun chatInserts(): Flow<ChatMsg>` as a `postgresChangeFlow<PostgresAction.Insert>` on `public.sleipnir_chat`);
  - `app/.../AppGraph.kt` (`chat: ChatController`).

**Interfaces:** `class ChatFeed(api: SupabaseHuginnApi, controller: ChatController)` with `suspend fun run()`. While
collected, it joins the channel and merges inserts. If the channel errors, it polls every 15 s. It always polls once
on start.

- [ ] **Step 1: Implement** these.
- [ ] **Step 2: Push and check CI.** It must build with the new dependency. If `realtime-kt` breaks the build, drop
  it and keep the poll (spec "Left to the builder").
- [ ] **Step 3: Commit** `feat(app): chat store and realtime feed`.

### Task 3: Jarvis screen

**Files:**
- Create: `app/.../ui/jarvis/JarvisScreen.kt`
- Modify:
  - `app/.../ui/AppNav.kt` (tab 4; pass and consume `NavState.prefill` into the draft);
  - `app/.../ui/today/TodayScreen.kt` (the Jarvis note uses `AppGraph.chat.latestJarvisLine()` when not null, else
    step 3's `jarvisLine`);
  - `app/src/main/AndroidManifest.xml` (`RECORD_AUDIO`; `<queries>` for `android.speech.RecognitionService`).

- [ ] **Step 1: Build the screen:**
  - the header (a 36 dp "J" avatar ringed in `Amber`, "Jarvis", "Coach · mirrored to Telegram" when
    `prefs.mirrorTelegram`, else "Coach", and the mic button);
  - a reversed `LazyColumn` of bubbles with a 3-dot typing indicator (alpha pulse over 1.2 s; static under "remove
    animations");
  - a pinned composer: the chips row, a pill `TextField` and a send `IconButton`;
  - failed bubbles get a retry icon with the content description "Retry sending";
  - `LaunchedEffect(Unit) { feed.run() }` while the screen is shown, and `controller.leave()` on dispose;
  - the mic uses `SpeechRecognizer.createSpeechRecognizer`, and the result goes into the draft (never auto-sent).
- [ ] **Step 2: Check on the phone:**
  - an app message gets a reply within seconds and appears on Telegram when the mirror is on;
  - a Telegram message shows in the app within 15 s;
  - airplane mode, then send, then retry gives no duplicates (Review focus 1);
  - mic denied (Review focus 5).
- [ ] **Step 3: Run** `./gradlew :core:test`, push, and check that CI is green.
- [ ] **Step 4: Commit** `feat(app): Jarvis chat tab`.
