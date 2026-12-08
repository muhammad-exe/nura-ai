package com.bemyeyes.app.detection;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Encapsulates a temporally verified visual scene snapshot.
 * Groups objects by spatial position (Center, Right, Left),
 * identifies the focal center object, and synthesizes natural, grammatically correct
 * Urdu, Roman Urdu, and English scene narrations.
 */
public class SceneSnapshot {

    private final List<DetectedItem> centerItems;
    private final List<DetectedItem> rightItems;
    private final List<DetectedItem> leftItems;
    private final List<String> sceneContextLabels;
    private final long timestamp;

    public SceneSnapshot(@NonNull List<DetectedItem> centerItems,
                         @NonNull List<DetectedItem> rightItems,
                         @NonNull List<DetectedItem> leftItems,
                         @Nullable List<String> sceneContextLabels,
                         long timestamp) {
        this.centerItems = Collections.unmodifiableList(new ArrayList<>(centerItems));
        this.rightItems = Collections.unmodifiableList(new ArrayList<>(rightItems));
        this.leftItems = Collections.unmodifiableList(new ArrayList<>(leftItems));
        this.sceneContextLabels = sceneContextLabels != null
                ? Collections.unmodifiableList(new ArrayList<>(sceneContextLabels))
                : Collections.emptyList();
        this.timestamp = timestamp;
    }

    @NonNull
    public List<DetectedItem> getCenterItems() {
        return centerItems;
    }

    @NonNull
    public List<DetectedItem> getRightItems() {
        return rightItems;
    }

    @NonNull
    public List<DetectedItem> getLeftItems() {
        return leftItems;
    }

    @NonNull
    public List<String> getSceneContextLabels() {
        return sceneContextLabels;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public int getTotalObjectCount() {
        return centerItems.size() + rightItems.size() + leftItems.size();
    }

    public boolean isEmpty() {
        return getTotalObjectCount() == 0;
    }

    @NonNull
    public List<DetectedItem> getAllItems() {
        List<DetectedItem> all = new ArrayList<>();
        all.addAll(centerItems);
        all.addAll(rightItems);
        all.addAll(leftItems);
        return all;
    }

    /**
     * Finds the object closest to the camera center focal area.
     */
    @Nullable
    public DetectedItem getFocalCenterItem(int frameWidth, int frameHeight) {
        List<DetectedItem> all = getAllItems();
        if (all.isEmpty()) return null;

        DetectedItem closest = null;
        double minDistance = Double.MAX_VALUE;

        for (DetectedItem item : all) {
            double dist = item.getCenterFocalDistance(frameWidth, frameHeight);
            if (dist < minDistance) {
                minDistance = dist;
                closest = item;
            }
        }
        return closest;
    }

    /**
     * Checks if ambient/full-frame labels reliably indicate a room/indoor context.
     * Only true if explicitly detected by on-device model.
     */
    public boolean isRoomContext() {
        for (String label : sceneContextLabels) {
            String lower = label.toLowerCase(Locale.ROOT);
            if (lower.contains("room") || lower.contains("indoor") || lower.contains("office")
                    || lower.contains("bedroom") || lower.contains("classroom")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Generates a natural, grammatically correct Urdu scene description.
     * Example: "آپ اس وقت ایک کمرے میں موجود ہیں۔ آپ کے سامنے ایک میز اور لیپ ٹاپ موجود ہے۔ آپ کے دائیں جانب ایک کرسی ہے جبکہ بائیں جانب پانی کی بوتل موجود ہے۔"
     */
    @NonNull
    public String generateCompleteUrduDescription() {
        if (isEmpty()) {
            return "کیمرے کے سامنے فی الحال کوئی چیز واضح طور پر نظر نہیں آ رہی۔ کیمرہ اپنے اردگرد گھما کر دیکھیں۔";
        }

        StringBuilder sb = new StringBuilder();

        // 1. Initial contextual intro (never invented, only if room/indoor label is detected)
        if (isRoomContext()) {
            sb.append("آپ اس وقت ایک کمرے میں موجود ہیں۔ ");
        } else {
            sb.append("آپ کے اردگرد چند اشیاء موجود ہیں۔ ");
        }

        // 2. Center items
        if (!centerItems.isEmpty()) {
            String centerList = formatItemsListUrdu(centerItems);
            sb.append("آپ کے سامنے ").append(centerList).append(" موجود ہے۔ ");
        }

        // 3. Right items
        if (!rightItems.isEmpty()) {
            String rightList = formatItemsListUrdu(rightItems);
            sb.append("آپ کے دائیں جانب ").append(rightList).append(" ہے");
        }

        // 4. Left items
        if (!leftItems.isEmpty()) {
            String leftList = formatItemsListUrdu(leftItems);
            if (!rightItems.isEmpty()) {
                sb.append(" جبکہ بائیں جانب ").append(leftList).append(" موجود ہے۔");
            } else {
                sb.append("آپ کے بائیں جانب ").append(leftList).append(" موجود ہے۔");
            }
        } else if (!rightItems.isEmpty()) {
            sb.append("۔");
        }

        return sb.toString().trim();
    }

    /**
     * Generates Roman Urdu description as audio fallback when native Urdu TTS is unavailable.
     */
    @NonNull
    public String generateCompleteRomanUrduDescription() {
        if (isEmpty()) {
            return "Camera ke samne filhal koi cheez wazeh tor par nazar nahi aa rahi. Camera thora aaspas ghuma kar dekhein.";
        }

        StringBuilder sb = new StringBuilder();
        if (isRoomContext()) {
            sb.append("Aap is waqt ek kamray mein maujood hain. ");
        } else {
            sb.append("Aapke aaspas kuch cheezain maujood hain. ");
        }

        if (!centerItems.isEmpty()) {
            String centerList = formatItemsListRoman(centerItems);
            sb.append("Aapke samne ").append(centerList).append(" maujood hai. ");
        }

        if (!rightItems.isEmpty()) {
            String rightList = formatItemsListRoman(rightItems);
            sb.append("Aapke right side par ").append(rightList).append(" hai");
        }

        if (!leftItems.isEmpty()) {
            String leftList = formatItemsListRoman(leftItems);
            if (!rightItems.isEmpty()) {
                sb.append(" jabke left side par ").append(leftList).append(" maujood hai.");
            } else {
                sb.append("Aapke left side par ").append(leftList).append(" maujood hai.");
            }
        } else if (!rightItems.isEmpty()) {
            sb.append(".");
        }

        return sb.toString().trim();
    }

    /**
     * Generates standard English description.
     */
    @NonNull
    public String generateCompleteEnglishDescription() {
        if (isEmpty()) {
            return "No objects currently in view. Please point the camera around your surroundings.";
        }

        StringBuilder sb = new StringBuilder();
        if (isRoomContext()) {
            sb.append("You are currently in a room. ");
        } else {
            sb.append("There are several objects around you. ");
        }

        if (!centerItems.isEmpty()) {
            String centerList = formatItemsListEnglish(centerItems);
            sb.append("In front of you, there is ").append(centerList).append(". ");
        }

        if (!rightItems.isEmpty()) {
            String rightList = formatItemsListEnglish(rightItems);
            sb.append("On your right side, there is ").append(rightList);
        }

        if (!leftItems.isEmpty()) {
            String leftList = formatItemsListEnglish(leftItems);
            if (!rightItems.isEmpty()) {
                sb.append(", and on your left side, there is ").append(leftList).append(".");
            } else {
                sb.append("On your left side, there is ").append(leftList).append(".");
            }
        } else if (!rightItems.isEmpty()) {
            sb.append(".");
        }

        return sb.toString().trim();
    }

    // --- Helper Formatting Utilities ---

    @NonNull
    public static String mapToUrduNoun(@Nullable String label) {
        if (label == null) return "چیز";
        String lower = label.trim().toLowerCase(Locale.ROOT);

        if (lower.contains("book") || lower.contains("novel")) return "کتاب";
        if (lower.contains("bottle") || lower.contains("drinkware")) return "پانی کی بوتل";
        if (lower.contains("mobile") || lower.contains("phone") || lower.contains("smartphone")) return "موبائل فون";
        if (lower.contains("laptop") || lower.contains("notebook")) return "لیپ ٹاپ";
        if (lower.contains("computer")) return "کمپیوٹر";
        if (lower.contains("chair") || lower.contains("seat")) return "کرسی";
        if (lower.contains("table") || lower.contains("desk")) return "میز";
        if (lower.contains("cup") || lower.contains("mug")) return "کپ";
        if (lower.contains("pen") || lower.contains("pencil")) return "قلم";
        if (lower.contains("glasses") || lower.contains("sunglasses")) return "عینک";
        if (lower.contains("clock") || lower.contains("watch")) return "گھڑی";
        if (lower.contains("door")) return "دروازہ";
        if (lower.contains("bag") || lower.contains("backpack")) return "بیگ";
        if (lower.contains("person") || lower.contains("human")) return "شخص";
        if (lower.contains("television") || lower.contains("tv")) return "ٹی وی";
        if (lower.contains("jacket") || lower.contains("coat")) return "جیکٹ";
        if (lower.contains("hand")) return "ہاتھ";

        return label;
    }

    @NonNull
    public static String mapToRomanNoun(@Nullable String label) {
        return ObjectAnnouncementFilter.mapToNaturalName(label);
    }

    private static String formatItemsListUrdu(List<DetectedItem> items) {
        if (items.isEmpty()) return "";
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (DetectedItem item : items) {
            String urdu = mapToUrduNoun(item.getLabel());
            counts.put(urdu, counts.getOrDefault(urdu, 0) + 1);
        }

        List<String> formatted = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > 1) {
                formatted.add(entry.getValue() + " " + entry.getKey());
            } else {
                formatted.add("ایک " + entry.getKey());
            }
        }

        if (formatted.size() == 1) {
            return formatted.get(0);
        } else if (formatted.size() == 2) {
            return formatted.get(0) + " اور " + formatted.get(1);
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < formatted.size(); i++) {
                if (i > 0) {
                    if (i == formatted.size() - 1) {
                        sb.append(" اور ");
                    } else {
                        sb.append("، ");
                    }
                }
                sb.append(formatted.get(i));
            }
            return sb.toString();
        }
    }

    private static String formatItemsListRoman(List<DetectedItem> items) {
        if (items.isEmpty()) return "";
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (DetectedItem item : items) {
            String roman = mapToRomanNoun(item.getLabel());
            counts.put(roman, counts.getOrDefault(roman, 0) + 1);
        }

        List<String> formatted = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > 1) {
                formatted.add(entry.getValue() + " " + entry.getKey());
            } else {
                formatted.add("ek " + entry.getKey());
            }
        }

        if (formatted.size() == 1) {
            return formatted.get(0);
        } else if (formatted.size() == 2) {
            return formatted.get(0) + " aur " + formatted.get(1);
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < formatted.size(); i++) {
                if (i > 0) {
                    if (i == formatted.size() - 1) {
                        sb.append(" aur ");
                    } else {
                        sb.append(", ");
                    }
                }
                sb.append(formatted.get(i));
            }
            return sb.toString();
        }
    }

    private static String formatItemsListEnglish(List<DetectedItem> items) {
        if (items.isEmpty()) return "";
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (DetectedItem item : items) {
            String en = item.getLabel();
            counts.put(en, counts.getOrDefault(en, 0) + 1);
        }

        List<String> formatted = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > 1) {
                formatted.add(entry.getValue() + " " + entry.getKey() + "s");
            } else {
                formatted.add("a " + entry.getKey());
            }
        }

        if (formatted.size() == 1) {
            return formatted.get(0);
        } else if (formatted.size() == 2) {
            return formatted.get(0) + " and " + formatted.get(1);
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < formatted.size(); i++) {
                if (i > 0) {
                    if (i == formatted.size() - 1) {
                        sb.append(" and ");
                    } else {
                        sb.append(", ");
                    }
                }
                sb.append(formatted.get(i));
            }
            return sb.toString();
        }
    }
}
