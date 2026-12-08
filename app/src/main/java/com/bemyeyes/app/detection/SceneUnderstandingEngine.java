package com.bemyeyes.app.detection;

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Intelligent Conversational Scene Understanding Engine (Phase 2.6).
 *
 * Provides:
 * 1. Initial Scene Description: Multi-frame temporal accumulation and stabilization,
 *    followed by a single complete natural Urdu description of the user's surroundings.
 * 2. Quiet Monitoring: Continues silent on-device tracking without repeating stationary objects.
 * 3. Conversational Question Answering:
 *    - "Mere samne kya hai?"
 *    - "Mere right side par kya hai?"
 *    - "Mere left side par kya hai?"
 *    - "Ye kya cheez hai?"
 *    - "Iska rang kya hai?"
 *    - "Mere aas paas kya hai?" / "Describe my surroundings"
 *    - "Scan and tell" (Full fresh rescan)
 *    - "Stop" (Immediate silence)
 */
public class SceneUnderstandingEngine {

    private static final String TAG = "SceneUnderstandingEngine";

    public enum State {
        INITIAL_STABILIZING,
        COLLECTING_INITIAL_SCENE,
        QUIET_MONITORING,
        RESCANNING
    }

    public enum VisualQueryType {
        FRONT,
        RIGHT,
        LEFT,
        WHAT_IS_THIS,
        COLOR,
        SURROUNDINGS,
        SCAN_AND_TELL,
        NEAR_ME,
        DESCRIBE_ROOM,
        STOP,
        EXIT_DETECTION,
        UNKNOWN
    }

    public static class SceneAnswer {
        private final VisualQueryType queryType;
        private final String urduResponse;
        private final String romanUrduResponse;
        private final String englishResponse;

        public SceneAnswer(@NonNull VisualQueryType queryType,
                           @NonNull String urduResponse,
                           @NonNull String romanUrduResponse,
                           @NonNull String englishResponse) {
            this.queryType = queryType;
            this.urduResponse = urduResponse;
            this.romanUrduResponse = romanUrduResponse;
            this.englishResponse = englishResponse;
        }

        @NonNull
        public VisualQueryType getQueryType() {
            return queryType;
        }

        @NonNull
        public String getUrduResponse() {
            return urduResponse;
        }

        @NonNull
        public String getRomanUrduResponse() {
            return romanUrduResponse;
        }

        @NonNull
        public String getEnglishResponse() {
            return englishResponse;
        }
    }

    public interface SceneUnderstandingListener {
        void onSceneDescriptionReady(@NonNull SceneSnapshot snapshot,
                                     @NonNull String urduText,
                                     @NonNull String romanUrduText,
                                     @NonNull String englishText,
                                     boolean isInitial);

        void onQueryAnswered(@NonNull SceneAnswer answer);

        void onStateChanged(@NonNull State oldState, @NonNull State newState);
    }

    private static volatile SceneUnderstandingEngine activeInstance;

    @Nullable
    public static SceneUnderstandingEngine getActiveInstance() {
        return activeInstance;
    }

    public static final int STABILIZING_FRAME_COUNT = 2;
    public static final int ACCUMULATION_FRAME_COUNT = 3;

    private final SceneUnderstandingListener listener;
    private State currentState = State.INITIAL_STABILIZING;

    private int stabilizingFramesSeen = 0;
    private final List<List<DetectedItem>> accumulationBuffer = new ArrayList<>();
    private final List<String> accumulatedContextLabels = new ArrayList<>();

    private SceneSnapshot currentSnapshot;
    private int latestFrameWidth = 1000;
    private int latestFrameHeight = 1000;

    private long initialDescriptionTimestamp = -1L;
    private int speechAnnouncementsCount = 0;

    public SceneUnderstandingEngine(@Nullable SceneUnderstandingListener listener) {
        this.listener = listener;
        this.currentSnapshot = new SceneSnapshot(
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                SystemClock.elapsedRealtime()
        );
    }

    public synchronized void registerAsActive() {
        activeInstance = this;
    }

    public synchronized void unregister() {
        if (activeInstance == this) {
            activeInstance = null;
        }
    }

    @NonNull
    public State getCurrentState() {
        return currentState;
    }

    @NonNull
    public SceneSnapshot getCurrentSnapshot() {
        return currentSnapshot;
    }

    public int getSpeechAnnouncementsCount() {
        return speechAnnouncementsCount;
    }

    public long getInitialDescriptionTimestamp() {
        return initialDescriptionTimestamp;
    }

    /**
     * Ingests a new analyzed camera frame with detected items and ambient context labels.
     */
    public synchronized void onFrameAnalyzed(@NonNull List<DetectedItem> items,
                                            @Nullable List<String> frameLabels,
                                            int frameWidth,
                                            int frameHeight) {
        this.latestFrameWidth = frameWidth > 0 ? frameWidth : this.latestFrameWidth;
        this.latestFrameHeight = frameHeight > 0 ? frameHeight : this.latestFrameHeight;

        switch (currentState) {
            case INITIAL_STABILIZING:
                stabilizingFramesSeen++;
                if (stabilizingFramesSeen >= STABILIZING_FRAME_COUNT) {
                    setState(State.COLLECTING_INITIAL_SCENE);
                }
                break;

            case COLLECTING_INITIAL_SCENE:
            case RESCANNING:
                accumulationBuffer.add(new ArrayList<>(items));
                if (frameLabels != null) {
                    accumulatedContextLabels.addAll(frameLabels);
                }

                if (accumulationBuffer.size() >= ACCUMULATION_FRAME_COUNT) {
                    boolean isInitial = (currentState == State.COLLECTING_INITIAL_SCENE);
                    buildSnapshotAndAnnounce(isInitial);
                    setState(State.QUIET_MONITORING);
                }
                break;

            case QUIET_MONITORING:
                // Silent background update: update snapshot without any automatic voice narration!
                updateSnapshotSilently(items, frameLabels);
                break;
        }
    }

    private synchronized void setState(@NonNull State newState) {
        if (this.currentState != newState) {
            State old = this.currentState;
            this.currentState = newState;
            Log.d(TAG, "State transition: " + old + " -> " + newState);
            if (listener != null) {
                listener.onStateChanged(old, newState);
            }
        }
    }

    /**
     * Merges multi-frame detections, removes transient noise, groups spatially,
     * and triggers a single complete scene announcement.
     */
    private synchronized void buildSnapshotAndAnnounce(boolean isInitial) {
        SceneSnapshot snapshot = synthesizeDeduplicatedSnapshot(accumulationBuffer, accumulatedContextLabels);
        this.currentSnapshot = snapshot;
        accumulationBuffer.clear();
        accumulatedContextLabels.clear();

        String urdu = snapshot.generateCompleteUrduDescription();
        String roman = snapshot.generateCompleteRomanUrduDescription();
        String english = snapshot.generateCompleteEnglishDescription();

        speechAnnouncementsCount++;
        if (isInitial) {
            initialDescriptionTimestamp = SystemClock.elapsedRealtime();
        }

        if (listener != null) {
            listener.onSceneDescriptionReady(snapshot, urdu, roman, english, isInitial);
        }
    }

    /**
     * Silently updates the current scene snapshot during QUIET_MONITORING.
     * ZERO automatic speech announcements are produced.
     */
    private synchronized void updateSnapshotSilently(@NonNull List<DetectedItem> items,
                                                    @Nullable List<String> frameLabels) {
        List<List<DetectedItem>> singleFrameList = Collections.singletonList(items);
        this.currentSnapshot = synthesizeDeduplicatedSnapshot(singleFrameList, frameLabels);
    }

    /**
     * Synthesizes a temporal snapshot with spatial grouping and duplicate removal.
     */
    @NonNull
    public SceneSnapshot synthesizeDeduplicatedSnapshot(@NonNull List<List<DetectedItem>> frameBatches,
                                                        @Nullable List<String> ambientLabels) {
        Map<String, DetectedItem> mergedCenter = new HashMap<>();
        Map<String, DetectedItem> mergedRight = new HashMap<>();
        Map<String, DetectedItem> mergedLeft = new HashMap<>();

        Map<String, Integer> occurrenceCount = new HashMap<>();

        int totalBatches = frameBatches.size();

        for (List<DetectedItem> frame : frameBatches) {
            Set<String> seenInBatch = new HashSet<>();
            for (DetectedItem item : frame) {
                String key = (item.getLabel() + "_" + item.getDirection().name()).toLowerCase(Locale.ROOT);
                seenInBatch.add(key);

                Map<String, DetectedItem> targetMap;
                if (item.getDirection() == ObjectAnnouncementFilter.SpatialDirection.CENTER) {
                    targetMap = mergedCenter;
                } else if (item.getDirection() == ObjectAnnouncementFilter.SpatialDirection.RIGHT) {
                    targetMap = mergedRight;
                } else {
                    targetMap = mergedLeft;
                }

                DetectedItem existing = targetMap.get(key);
                if (existing == null || item.getConfidence() > existing.getConfidence()) {
                    ColorClassifier.ColorResult color = (item.getDominantColor() != ColorClassifier.UNKNOWN)
                            ? item.getDominantColor()
                            : (existing != null ? existing.getDominantColor() : ColorClassifier.UNKNOWN);

                    DetectedItem updated = new DetectedItem(
                            item.getBoundingBox(),
                            item.getLabel(),
                            Math.max(item.getConfidence(), existing != null ? existing.getConfidence() : item.getConfidence()),
                            item.getDirection(),
                            color,
                            existing != null ? existing.getPersistenceCount() + 1 : 1
                    );
                    targetMap.put(key, updated);
                } else {
                    existing.incrementPersistence();
                }
            }

            for (String key : seenInBatch) {
                occurrenceCount.put(key, occurrenceCount.getOrDefault(key, 0) + 1);
            }
        }

        // Filter out transient items if multi-frame accumulation was used
        List<DetectedItem> centerItems = filterStableItems(mergedCenter, occurrenceCount, totalBatches);
        List<DetectedItem> rightItems = filterStableItems(mergedRight, occurrenceCount, totalBatches);
        List<DetectedItem> leftItems = filterStableItems(mergedLeft, occurrenceCount, totalBatches);

        return new SceneSnapshot(
                centerItems,
                rightItems,
                leftItems,
                ambientLabels,
                SystemClock.elapsedRealtime()
        );
    }

    private List<DetectedItem> filterStableItems(Map<String, DetectedItem> items,
                                                 Map<String, Integer> occurrenceCount,
                                                 int totalBatches) {
        List<DetectedItem> result = new ArrayList<>();
        for (Map.Entry<String, DetectedItem> entry : items.entrySet()) {
            DetectedItem item = entry.getValue();
            int count = occurrenceCount.getOrDefault(entry.getKey(), 1);
            // If multiple frames were collected, require confidence >= 0.50 OR appearance in >1 frame
            if (totalBatches > 1) {
                if (item.getConfidence() >= 0.50f || count >= 2) {
                    result.add(item);
                }
            } else {
                if (item.getConfidence() >= ObjectAnnouncementFilter.DEFAULT_MIN_CONFIDENCE) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    /**
     * Triggers a fresh full-scene rescan ("Scan and tell").
     */
    public synchronized void triggerRescan() {
        accumulationBuffer.clear();
        accumulatedContextLabels.clear();
        setState(State.RESCANNING);
        Log.i(TAG, "Full scene rescan triggered");
    }

    /**
     * Parses a natural language voice query into discrete VisualQueryType.
     */
    @NonNull
    public static VisualQueryType parseQueryType(@Nullable String query) {
        if (query == null) return VisualQueryType.UNKNOWN;
        String lower = query.trim().toLowerCase(Locale.ROOT);

        // Stop
        if (lower.equals("stop") || lower.equals("chup") || lower.equals("ruko") || lower.equals("bas")
                || lower.contains("stop speech") || lower.contains("khamoosh") || lower.contains("chup karo")
                || lower.contains("stop announcements") || lower.contains("announcements band")) {
            return VisualQueryType.STOP;
        }

        // Exit object detection
        if (lower.contains("exit object detection") || lower.contains("exit detection")
                || lower.contains("close detection") || lower.contains("detector band karo")
                || lower.contains("object detection band karo")) {
            return VisualQueryType.EXIT_DETECTION;
        }

        // Surroundings (Check before near me to avoid partial substring matching on 'paas')
        if (lower.contains("aas paas") || lower.contains("aaspas") || lower.contains("as paas")
                || lower.contains("surroundings") || lower.contains("describe my surroundings") || lower.contains("mahaul") || lower.contains("kya kya hai")) {
            return VisualQueryType.SURROUNDINGS;
        }

        // Near me
        if (lower.contains("near me") || lower.contains("qareeb kya") || lower.contains("kareeb kya")
                || lower.contains("mere pass kya") || lower.contains("mere qareeb") || lower.contains("close to me")
                || lower.contains("sab se qareeb") || lower.contains("sab se kareeb")) {
            return VisualQueryType.NEAR_ME;
        }

        // Describe room
        if (lower.contains("describe the room") || lower.contains("kamra describe") || lower.contains("room describe")
                || lower.contains("kamre mein kya") || lower.contains("room mein kya")) {
            return VisualQueryType.DESCRIBE_ROOM;
        }

        // Scan and tell
        if (lower.contains("scan and tell") || lower.contains("scan karo") || lower.contains("rescan")
                || lower.contains("dobara scan") || lower.contains("phir se scan") || lower.contains("scan karke batao")) {
            return VisualQueryType.SCAN_AND_TELL;
        }

        // Front
        if (lower.contains("samne kya") || lower.contains("samnay kya") || lower.contains("front")
                || lower.contains("mere samne") || lower.contains("in front of me") || lower.contains("aage kya hai")) {
            return VisualQueryType.FRONT;
        }

        // Right
        if (lower.contains("right side") || lower.contains("right par") || lower.contains("daayen")
                || lower.contains("dayen") || lower.contains("right mein") || lower.contains("on my right")) {
            return VisualQueryType.RIGHT;
        }

        // Left
        if (lower.contains("left side") || lower.contains("left par") || lower.contains("baayen")
                || lower.contains("bayen") || lower.contains("left mein") || lower.contains("on my left")) {
            return VisualQueryType.LEFT;
        }

        // Color
        if (lower.contains("rang kya") || lower.contains("color kya") || lower.contains("what color")
                || lower.contains("kis rang") || lower.contains("rang batao") || lower.contains("color batao")) {
            return VisualQueryType.COLOR;
        }

        // What is this
        if (lower.contains("ye kya") || lower.contains("yeh kya") || lower.contains("what is this")
                || lower.contains("ye cheez") || lower.contains("ye kon si cheez")) {
            return VisualQueryType.WHAT_IS_THIS;
        }

        return VisualQueryType.UNKNOWN;
    }

    /**
     * Answers a conversational visual question about the surroundings.
     */
    @NonNull
    public synchronized SceneAnswer answerQuery(@NonNull VisualQueryType type) {
        SceneAnswer answer;
        switch (type) {
            case FRONT:
                answer = answerFrontQuery();
                break;
            case RIGHT:
                answer = answerRightQuery();
                break;
            case LEFT:
                answer = answerLeftQuery();
                break;
            case WHAT_IS_THIS:
                answer = answerWhatIsThisQuery();
                break;
            case COLOR:
                answer = answerColorQuery();
                break;
            case SURROUNDINGS:
            case DESCRIBE_ROOM:
                answer = answerSurroundingsQuery();
                break;
            case NEAR_ME:
                answer = answerNearMeQuery();
                break;
            case EXIT_DETECTION:
                answer = new SceneAnswer(
                        VisualQueryType.EXIT_DETECTION,
                        "آبجیکٹ ڈیٹیکشن بند کی جا رہی ہے۔",
                        "Object detection band ki ja rahi hai.",
                        "Exiting object detection."
                );
                break;
            case SCAN_AND_TELL:
                triggerRescan();
                answer = new SceneAnswer(
                        VisualQueryType.SCAN_AND_TELL,
                        "منظر کو دوبارہ اسکین کیا جا رہا ہے، ایک لمحہ رکیں۔",
                        "Manzar ko dobara scan kiya ja raha hai, ek lamha rukien.",
                        "Rescanning surroundings, please hold steady for a moment."
                );
                break;
            case STOP:
                answer = new SceneAnswer(
                        VisualQueryType.STOP,
                        "خاموش۔",
                        "Khamoosh.",
                        "Stopped."
                );
                break;
            default:
                answer = new SceneAnswer(
                        VisualQueryType.UNKNOWN,
                        "معذرت، میں آپ کا سوال نہیں سمجھ سکا۔ آپ پوچھ سکتے ہیں کہ سامنے کیا ہے یا اس کا رنگ کیا ہے۔",
                        "Maazrat, main aapka sawal nahi samajh saka. Aap pooch sakte hain ke samne kya hai ya iska rang kya hai.",
                        "I did not understand the question. You can ask what is in front of you or what color it is."
                );
                break;
        }

        speechAnnouncementsCount++;
        if (listener != null) {
            listener.onQueryAnswered(answer);
        }
        return answer;
    }

    @NonNull
    public synchronized SceneAnswer answerNaturalQuery(@Nullable String rawQuery) {
        VisualQueryType type = parseQueryType(rawQuery);
        Log.i(TAG, "[NATURAL_QUERY] Raw query: '" + rawQuery + "' -> Parsed as VisualQueryType: " + type);
        return answerQuery(type);
    }

    private SceneAnswer answerFrontQuery() {
        List<DetectedItem> center = currentSnapshot.getCenterItems();
        if (center.isEmpty()) {
            return new SceneAnswer(
                    VisualQueryType.FRONT,
                    "آپ کے بالکل سامنے کوئی چیز نظر نہیں آ رہی۔",
                    "Aapke bilkul samne koi cheez nazar nahi aa rahi.",
                    "There are no objects directly in front of you."
            );
        }

        StringBuilder urdu = new StringBuilder("آپ کے سامنے ");
        StringBuilder roman = new StringBuilder("Aapke samne ");
        StringBuilder eng = new StringBuilder("In front of you is ");

        for (int i = 0; i < center.size(); i++) {
            DetectedItem item = center.get(i);
            if (i > 0) {
                urdu.append(i == center.size() - 1 ? " اور " : "، ");
                roman.append(i == center.size() - 1 ? " aur " : ", ");
                eng.append(i == center.size() - 1 ? " and " : ", ");
            }
            urdu.append("ایک ").append(SceneSnapshot.mapToUrduNoun(item.getLabel()));
            roman.append("ek ").append(SceneSnapshot.mapToRomanNoun(item.getLabel()));
            eng.append("a ").append(item.getLabel());
        }

        urdu.append(" موجود ہے۔");
        roman.append(" maujood hai.");
        eng.append(".");

        return new SceneAnswer(VisualQueryType.FRONT, urdu.toString(), roman.toString(), eng.toString());
    }

    private SceneAnswer answerRightQuery() {
        List<DetectedItem> right = currentSnapshot.getRightItems();
        if (right.isEmpty()) {
            return new SceneAnswer(
                    VisualQueryType.RIGHT,
                    "آپ کے دائیں جانب کوئی چیز نظر نہیں آ رہی۔",
                    "Aapke right side par koi cheez nazar nahi aa rahi.",
                    "There are no objects on your right side."
            );
        }

        StringBuilder urdu = new StringBuilder("آپ کے دائیں جانب ");
        StringBuilder roman = new StringBuilder("Aapke right side par ");
        StringBuilder eng = new StringBuilder("On your right side is ");

        for (int i = 0; i < right.size(); i++) {
            DetectedItem item = right.get(i);
            if (i > 0) {
                urdu.append(i == right.size() - 1 ? " اور " : "، ");
                roman.append(i == right.size() - 1 ? " aur " : ", ");
                eng.append(i == right.size() - 1 ? " and " : ", ");
            }
            urdu.append("ایک ").append(SceneSnapshot.mapToUrduNoun(item.getLabel()));
            roman.append("ek ").append(SceneSnapshot.mapToRomanNoun(item.getLabel()));
            eng.append("a ").append(item.getLabel());
        }

        urdu.append(" موجود ہے۔");
        roman.append(" maujood hai.");
        eng.append(".");

        return new SceneAnswer(VisualQueryType.RIGHT, urdu.toString(), roman.toString(), eng.toString());
    }

    private SceneAnswer answerLeftQuery() {
        List<DetectedItem> left = currentSnapshot.getLeftItems();
        if (left.isEmpty()) {
            return new SceneAnswer(
                    VisualQueryType.LEFT,
                    "آپ کے بائیں جانب کوئی چیز نظر نہیں آ رہی۔",
                    "Aapke left side par koi cheez nazar nahi aa rahi.",
                    "There are no objects on your left side."
            );
        }

        StringBuilder urdu = new StringBuilder("آپ کے بائیں جانب ");
        StringBuilder roman = new StringBuilder("Aapke left side par ");
        StringBuilder eng = new StringBuilder("On your left side is ");

        for (int i = 0; i < left.size(); i++) {
            DetectedItem item = left.get(i);
            if (i > 0) {
                urdu.append(i == left.size() - 1 ? " اور " : "، ");
                roman.append(i == left.size() - 1 ? " aur " : ", ");
                eng.append(i == left.size() - 1 ? " and " : ", ");
            }
            urdu.append("ایک ").append(SceneSnapshot.mapToUrduNoun(item.getLabel()));
            roman.append("ek ").append(SceneSnapshot.mapToRomanNoun(item.getLabel()));
            eng.append("a ").append(item.getLabel());
        }

        urdu.append(" موجود ہے۔");
        roman.append(" maujood hai.");
        eng.append(".");

        return new SceneAnswer(VisualQueryType.LEFT, urdu.toString(), roman.toString(), eng.toString());
    }

    private SceneAnswer answerWhatIsThisQuery() {
        DetectedItem focal = currentSnapshot.getFocalCenterItem(latestFrameWidth, latestFrameHeight);
        if (focal == null || focal.getConfidence() < 0.45f) {
            return new SceneAnswer(
                    VisualQueryType.WHAT_IS_THIS,
                    "مجھے اس چیز کی واضح شناخت نہیں ہو سکی۔ کیمرہ تھوڑا قریب کریں یا سیدھا کریں۔",
                    "Mujhe is cheez ki wazeh shanakht nahi ho saki. Camera ko thora kareeb karein ya seedha karein.",
                    "I could not identify this object clearly. Please bring the camera a bit closer or steady."
            );
        }

        String urduNoun = SceneSnapshot.mapToUrduNoun(focal.getLabel());
        String romanNoun = SceneSnapshot.mapToRomanNoun(focal.getLabel());

        String urdu = "یہ ایک " + urduNoun + " معلوم ہوتا ہے۔";
        String roman = "Ye ek " + romanNoun + " maloom hota hai.";
        String eng = "This appears to be a " + focal.getLabel() + ".";

        return new SceneAnswer(VisualQueryType.WHAT_IS_THIS, urdu, roman, eng);
    }

    private SceneAnswer answerColorQuery() {
        DetectedItem focal = currentSnapshot.getFocalCenterItem(latestFrameWidth, latestFrameHeight);
        if (focal == null || focal.getDominantColor() == ColorClassifier.UNKNOWN) {
            return new SceneAnswer(
                    VisualQueryType.COLOR,
                    "سامنے کوئی واضح چیز موجود نہیں ہے جس کا رنگ بتایا جا سکے۔ کیمرہ اس چیز کے سامنے کریں۔",
                    "Samne koi wazeh cheez maujood nahi hai jiska rang bataya ja sakay. Camera us cheez ke samne karein.",
                    "No clear object is in focus to detect its color. Please point the camera directly at the item."
            );
        }

        ColorClassifier.ColorResult color = focal.getDominantColor();
        String urduNoun = SceneSnapshot.mapToUrduNoun(focal.getLabel());
        String romanNoun = SceneSnapshot.mapToRomanNoun(focal.getLabel());

        String urdu = "اس " + urduNoun + " کا رنگ بنیادی طور پر " + color.getUrduName() + " ہے۔";
        String roman = "Is " + romanNoun + " ka rang bunyadi tor par " + color.getRomanUrduName() + " hai.";
        String eng = "The dominant color of this " + focal.getLabel() + " is " + color.getEnglishName() + ".";

        return new SceneAnswer(VisualQueryType.COLOR, urdu, roman, eng);
    }

    private SceneAnswer answerSurroundingsQuery() {
        return new SceneAnswer(
                VisualQueryType.SURROUNDINGS,
                currentSnapshot.generateCompleteUrduDescription(),
                currentSnapshot.generateCompleteRomanUrduDescription(),
                currentSnapshot.generateCompleteEnglishDescription()
        );
    }

    private SceneAnswer answerNearMeQuery() {
        List<DetectedItem> allItems = new ArrayList<>();
        allItems.addAll(currentSnapshot.getCenterItems());
        allItems.addAll(currentSnapshot.getLeftItems());
        allItems.addAll(currentSnapshot.getRightItems());

        if (allItems.isEmpty()) {
            return new SceneAnswer(
                    VisualQueryType.NEAR_ME,
                    "آپ کے قریب کوئی واضح چیز نظر نہیں آ رہی۔",
                    "Aapke qareeb koi wazeh cheez nazar nahi aa rahi.",
                    "No clear objects are detected near you."
            );
        }

        // Find item with largest bounding box area (closer objects appear larger)
        DetectedItem closest = allItems.get(0);
        int maxArea = closest.getBoundingBox().width() * closest.getBoundingBox().height();
        for (int i = 1; i < allItems.size(); i++) {
            DetectedItem item = allItems.get(i);
            int area = item.getBoundingBox().width() * item.getBoundingBox().height();
            if (area > maxArea) {
                maxArea = area;
                closest = item;
            }
        }

        String urduNoun = SceneSnapshot.mapToUrduNoun(closest.getLabel());
        String romanNoun = SceneSnapshot.mapToRomanNoun(closest.getLabel());
        String dirUrdu = closest.getDirection() == ObjectAnnouncementFilter.SpatialDirection.CENTER ? "سامنے" :
                (closest.getDirection() == ObjectAnnouncementFilter.SpatialDirection.RIGHT ? "دائیں جانب" : "بائیں جانب");
        String dirRoman = closest.getDirection() == ObjectAnnouncementFilter.SpatialDirection.CENTER ? "samne" :
                (closest.getDirection() == ObjectAnnouncementFilter.SpatialDirection.RIGHT ? "right side par" : "left side par");
        String dirEng = closest.getDirection() == ObjectAnnouncementFilter.SpatialDirection.CENTER ? "in front of you" :
                (closest.getDirection() == ObjectAnnouncementFilter.SpatialDirection.RIGHT ? "on your right" : "on your left");

        String urdu = "آپ کے سب سے قریب " + dirUrdu + " ایک " + urduNoun + " موجود ہے۔";
        String roman = "Aapke sab se qareeb " + dirRoman + " ek " + romanNoun + " maujood hai.";
        String eng = "Nearest to you " + dirEng + " is a " + closest.getLabel() + ".";

        return new SceneAnswer(VisualQueryType.NEAR_ME, urdu, roman, eng);
    }

    public synchronized void reset() {
        this.currentState = State.INITIAL_STABILIZING;
        this.stabilizingFramesSeen = 0;
        this.accumulationBuffer.clear();
        this.accumulatedContextLabels.clear();
        this.currentSnapshot = new SceneSnapshot(
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                SystemClock.elapsedRealtime()
        );
        this.initialDescriptionTimestamp = -1L;
        this.speechAnnouncementsCount = 0;
    }
}
