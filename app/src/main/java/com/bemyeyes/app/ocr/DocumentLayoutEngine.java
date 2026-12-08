package com.bemyeyes.app.ocr;

import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Intelligent Document Layout and Main Content Selection Engine.
 *
 * Deterministic geometric, structural, and semantic-rule pipeline (no generative AI, no cloud):
 * - Separates MAIN CONTENT (headings, paragraphs, numbered/bulleted lists, content tables)
 *   from PAGE METADATA (running headers, book titles, page numbers, footers, ISBN/copyright/publisher)
 *   and NON-CONTENT (footnotes, non-essential captions, marginal sidebars, watermarks, noise).
 * - Preserves genuine article/chapter headings even when near the top of the page.
 * - Supports multi-page cross-page running header/footer detection.
 * - Reconstructs LTR (English) and RTL (Urdu) two-column reading order and hyphenated words.
 */
public class DocumentLayoutEngine {

    public enum BlockType {
        HEADING,
        MAIN_PARAGRAPH,
        LIST_ITEM,
        TABLE_ROW,
        PAGE_HEADER,
        PAGE_NUMBER,
        PAGE_FOOTER,
        PUBLISHER_METADATA,
        FOOTNOTE,
        CAPTION,
        SIDEBAR,
        DECORATIVE_NOISE
    }

    public static class TextLine {
        public final String text;
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;
        public final float confidence;

        public TextLine(@NonNull String text, @NonNull Rect boundingBox, float confidence) {
            this(text, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, confidence);
        }

        public TextLine(@NonNull String text, int left, int top, int right, int bottom, float confidence) {
            this.text = text.trim();
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.confidence = confidence;
        }

        public int getHeight() {
            return Math.max(0, bottom - top);
        }

        public int getWidth() {
            return Math.max(0, right - left);
        }

        public int getCenterX() {
            return left + (right - left) / 2;
        }

        public int getCenterY() {
            return top + (bottom - top) / 2;
        }
    }

    public static class LayoutSection {
        public final BlockType type;
        public final String text;
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;
        public final int column; // 0 = single/left, 1 = right
        public final int readingOrder;
        public final float confidence;

        public LayoutSection(@NonNull BlockType type,
                             @NonNull String text,
                             int left, int top, int right, int bottom,
                             int column,
                             int readingOrder,
                             float confidence) {
            this.type = type;
            this.text = text;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.column = column;
            this.readingOrder = readingOrder;
            this.confidence = confidence;
        }

        public boolean isMainContent() {
            return type == BlockType.HEADING
                    || type == BlockType.MAIN_PARAGRAPH
                    || type == BlockType.LIST_ITEM
                    || type == BlockType.TABLE_ROW;
        }

        public int getHeight() {
            return Math.max(0, bottom - top);
        }

        public int getWidth() {
            return Math.max(0, right - left);
        }
    }

    public static class DocumentLayout {
        public final List<LayoutSection> sections;
        public final String detectedPageNumber;
        public final boolean isMultiColumn;
        public final boolean isAmbiguous;
        public final boolean hasUncertainContent;
        public final List<String> marginCandidates;

        public DocumentLayout(@NonNull List<LayoutSection> sections,
                              @Nullable String detectedPageNumber,
                              boolean isMultiColumn,
                              boolean isAmbiguous) {
            this(sections, detectedPageNumber, isMultiColumn, isAmbiguous, false, Collections.emptyList());
        }

        public DocumentLayout(@NonNull List<LayoutSection> sections,
                              @Nullable String detectedPageNumber,
                              boolean isMultiColumn,
                              boolean isAmbiguous,
                              boolean hasUncertainContent,
                              @NonNull List<String> marginCandidates) {
            this.sections = Collections.unmodifiableList(sections);
            this.detectedPageNumber = detectedPageNumber;
            this.isMultiColumn = isMultiColumn;
            this.isAmbiguous = isAmbiguous;
            this.hasUncertainContent = hasUncertainContent;
            this.marginCandidates = Collections.unmodifiableList(marginCandidates);
        }

        @NonNull
        public String getMainReadingText() {
            StringBuilder sb = new StringBuilder();
            for (LayoutSection s : sections) {
                if (s.isMainContent()) {
                    if (sb.length() > 0) {
                        sb.append("\n\n");
                    }
                    sb.append(s.text);
                }
            }
            return sb.toString().trim();
        }

        @NonNull
        public String getFullPageText() {
            StringBuilder sb = new StringBuilder();
            for (LayoutSection s : sections) {
                if (sb.length() > 0) {
                    sb.append("\n");
                }
                sb.append(s.text);
            }
            return sb.toString().trim();
        }

        @NonNull
        public List<LayoutSection> getMainParagraphs() {
            List<LayoutSection> list = new ArrayList<>();
            for (LayoutSection s : sections) {
                if (s.type == BlockType.MAIN_PARAGRAPH || s.type == BlockType.LIST_ITEM) {
                    list.add(s);
                }
            }
            return list;
        }

        @NonNull
        public List<LayoutSection> getHeadings() {
            List<LayoutSection> list = new ArrayList<>();
            for (LayoutSection s : sections) {
                if (s.type == BlockType.HEADING) {
                    list.add(s);
                }
            }
            return list;
        }

        @NonNull
        public List<LayoutSection> getFootnotes() {
            List<LayoutSection> list = new ArrayList<>();
            for (LayoutSection s : sections) {
                if (s.type == BlockType.FOOTNOTE) {
                    list.add(s);
                }
            }
            return list;
        }
    }

    private static final Pattern PAGE_NUMBER_PATTERN =
            Pattern.compile("^(?:page|safah|صفحہ|p\\.|pg\\.)?\\s*[-\\[]*([0-9]{1,5}|[۰-۹]{1,5})[-\\]]*$", Pattern.CASE_INSENSITIVE);

    private static final Pattern LIST_ITEM_PATTERN =
            Pattern.compile("^\\s*(?:\\d{1,3}[\\.)]|[a-zA-Z][\\.)]|[•\\-\\*\\u2022\\u25CF])\\s+\\S.*");

    private static final Pattern SECTION_HEADING_PATTERN =
            Pattern.compile("^\\s*(?:\\d+(?:\\.\\d+)+\\s+\\S.*|(?:chapter|section|unit|part|lesson)\\s+\\d+[:\\.\\s].*)", Pattern.CASE_INSENSITIVE);

    private static final Pattern ISBN_COPYRIGHT_PATTERN =
            Pattern.compile("(?:\\bisbn\\b|copyright|\\u00A9|all rights reserved|published by|printed in|first edition|library of congress)", Pattern.CASE_INSENSITIVE);

    private static final Pattern WATERMARK_PATTERN =
            Pattern.compile("^(?:draft|confidential|sample|watermark|do not distribute|for review only|internal use only)$", Pattern.CASE_INSENSITIVE);

    /**
     * Single-page convenience overload.
     */
    @NonNull
    public static DocumentLayout analyzeLayout(@NonNull List<TextLine> rawLines,
                                               int pageWidth,
                                               int pageHeight,
                                               boolean isRtlUrdu) {
        return analyzeLayout(rawLines, pageWidth, pageHeight, isRtlUrdu, null);
    }

    /**
     * Analyzes detected OCR text lines using multi-signal geometric, structural, semantic,
     * and cross-page repetition rules.
     */
    @NonNull
    public static DocumentLayout analyzeLayout(@NonNull List<TextLine> rawLines,
                                               int pageWidth,
                                               int pageHeight,
                                               boolean isRtlUrdu,
                                               @Nullable Set<String> repeatedMarginTexts) {
        if (rawLines.isEmpty() || pageWidth <= 0 || pageHeight <= 0) {
            return new DocumentLayout(Collections.emptyList(), null, false, false);
        }

        // Pre-sort top-to-bottom so gap/neighbor context is accurate during classification
        List<TextLine> sortedRaw = new ArrayList<>(rawLines);
        Collections.sort(sortedRaw, (a, b) -> {
            if (Math.abs(a.top - b.top) <= 8) {
                return Integer.compare(a.left, b.left);
            }
            return Integer.compare(a.top, b.top);
        });

        // 1. Calculate median line height to distinguish headings and footnotes
        List<Integer> heights = new ArrayList<>();
        for (TextLine l : sortedRaw) {
            if (l.getHeight() > 5) {
                heights.add(l.getHeight());
            }
        }
        Collections.sort(heights);
        int medianHeight = heights.isEmpty() ? 24 : heights.get(heights.size() / 2);

        // 2. Multi-column detection (examine horizontal split in body area)
        int midX = pageWidth / 2;
        int leftColCount = 0;
        int rightColCount = 0;
        int candidateBodyLines = 0;
        for (TextLine l : sortedRaw) {
            float topR = (float) l.top / pageHeight;
            float btmR = (float) l.bottom / pageHeight;
            if (topR > 0.10f && btmR < 0.88f) {
                candidateBodyLines++;
            }
            if (l.right < (pageWidth * 0.52f)) {
                leftColCount++;
            } else if (l.left > (pageWidth * 0.48f)) {
                rightColCount++;
            }
        }
        int totalCols = leftColCount + rightColCount;
        boolean isMultiColumn = (leftColCount >= 2 && rightColCount >= 2
                && (totalCols >= (candidateBodyLines * 0.60f) || totalCols >= (sortedRaw.size() * 0.50f)));

        // 3. Multi-signal classification of each line
        String detectedPageNo = null;
        int uncertainCount = 0;
        List<LayoutSection> classifiedSections = new ArrayList<>();
        List<String> marginCandidates = new ArrayList<>();

        for (int i = 0; i < sortedRaw.size(); i++) {
            TextLine line = sortedRaw.get(i);
            String text = line.text != null ? line.text.trim() : "";
            if (text.isEmpty()) continue;

            // Filter single-character non-alphanumeric border artifacts
            if (text.length() == 1 && !Character.isLetterOrDigit(text.charAt(0))) {
                continue;
            }

            if (line.confidence < 0.55f) {
                uncertainCount++;
            }

            float topRatio = (float) line.top / pageHeight;
            float bottomRatio = (float) line.bottom / pageHeight;
            int lineHeight = line.getHeight();
            int gapToNext = (i + 1 < sortedRaw.size()) ? (sortedRaw.get(i + 1).top - line.bottom) : Integer.MAX_VALUE;

            int column = 0;
            if (isMultiColumn) {
                column = (line.getCenterX() > midX) ? 1 : 0;
            }

            BlockType type;
            String normalizedMargin = normalizeMarginText(text);
            boolean isMarginZoneTop = topRatio < 0.12f;
            boolean isMarginZoneBottom = bottomRatio > 0.88f;

            if (isMarginZoneTop || isMarginZoneBottom) {
                if (!normalizedMargin.isEmpty() && text.length() <= 80) {
                    marginCandidates.add(normalizedMargin);
                }
            }

            // Priority 1: Decorative / Watermark / Garbage noise
            if (isWatermarkOrDecorative(text, line.confidence)) {
                type = BlockType.DECORATIVE_NOISE;
            }
            // Priority 2: Publisher / Copyright / ISBN metadata
            else if (isPublisherOrCopyright(text)) {
                type = BlockType.PUBLISHER_METADATA;
            }
            // Priority 3: Page Number in top/bottom margin
            else if ((isMarginZoneTop || isMarginZoneBottom) && isPageNumberBlock(text)) {
                type = BlockType.PAGE_NUMBER;
                String extracted = extractPageNumber(text);
                if (detectedPageNo == null && extracted != null) {
                    detectedPageNo = extracted;
                }
            }
            // Priority 4: Cross-page repeated running header or footer
            else if (repeatedMarginTexts != null && (isMarginZoneTop || isMarginZoneBottom)
                    && repeatedMarginTexts.contains(normalizedMargin)) {
                type = isMarginZoneTop ? BlockType.PAGE_HEADER : BlockType.PAGE_FOOTER;
            }
            // Priority 5: Top zone analysis (Distinguish Running Header vs Genuine Article/Chapter Heading!)
            else if (topRatio < 0.10f) {
                boolean isLargerHeading = lineHeight >= (medianHeight * 1.18f);
                boolean isSectionHeading = SECTION_HEADING_PATTERN.matcher(text).matches();
                boolean isRunningHeaderStyle = isLikelyRunningHeader(text, lineHeight, medianHeight, gapToNext, topRatio);

                if (isRunningHeaderStyle && !isLargerHeading) {
                    type = BlockType.PAGE_HEADER;
                } else if (isLargerHeading || isSectionHeading || (text.split("\\s+").length <= 10 && !text.endsWith("."))) {
                    type = BlockType.HEADING;
                } else {
                    type = BlockType.MAIN_PARAGRAPH;
                }
            }
            // Priority 6: Bottom margin running footer
            else if (bottomRatio > 0.90f) {
                type = BlockType.PAGE_FOOTER;
            }
            // Priority 7: Footnotes near bottom with smaller font
            else if (bottomRatio > 0.82f && lineHeight < (medianHeight * 0.85f)) {
                type = BlockType.FOOTNOTE;
            }
            // Priority 8: Captions / Figure labels
            else if (isCaptionText(text)) {
                type = BlockType.CAPTION;
            }
            // Priority 9: List / Numbered Step items (Main Content!)
            else if (LIST_ITEM_PATTERN.matcher(text).matches()) {
                type = BlockType.LIST_ITEM;
            }
            // Priority 10: Genuine Heading / Subheading in body
            else if (isBodyHeading(text, line, medianHeight, pageWidth, gapToNext)) {
                type = BlockType.HEADING;
            }
            // Priority 11: Narrow Sidebar / Marginalia
            else if (line.getWidth() < (pageWidth * 0.20f)
                    && (line.left < pageWidth * 0.08f || line.right > pageWidth * 0.92f)
                    && text.split("\\s+").length <= 3) {
                type = BlockType.SIDEBAR;
            }
            // Default: Main Paragraph
            else {
                type = BlockType.MAIN_PARAGRAPH;
            }

            classifiedSections.add(new LayoutSection(
                    type, text, line.left, line.top, line.right, line.bottom, column, 0, line.confidence
            ));
        }

        // 4. Sort in natural reading order (LTR for English, RTL for Urdu)
        Collections.sort(classifiedSections, new Comparator<LayoutSection>() {
            @Override
            public int compare(LayoutSection a, LayoutSection b) {
                if (isMultiColumn && a.column != b.column) {
                    if (isRtlUrdu) {
                        return Integer.compare(b.column, a.column);
                    } else {
                        return Integer.compare(a.column, b.column);
                    }
                }
                if (Math.abs(a.top - b.top) <= 8) {
                    return Integer.compare(a.left, b.left);
                }
                return Integer.compare(a.top, b.top);
            }
        });

        // 5. Merge consecutive lines of the same paragraph (preserving list items and headings)
        List<LayoutSection> merged = mergeParagraphLines(classifiedSections);

        boolean isAmbiguous = (sortedRaw.size() > 5 && leftColCount > 0 && rightColCount > 0 && !isMultiColumn);
        boolean hasUncertain = (sortedRaw.size() > 0 && ((float) uncertainCount / sortedRaw.size()) > 0.35f);

        return new DocumentLayout(merged, detectedPageNo, isMultiColumn, isAmbiguous, hasUncertain, marginCandidates);
    }

    private static boolean isLikelyRunningHeader(@NonNull String text,
                                                 int lineHeight,
                                                 int medianHeight,
                                                 int gapToNext,
                                                 float topRatio) {
        if (topRatio >= 0.09f) {
            return false;
        }
        // All-caps running header at very top (e.g., "CHAPTER 4: CELL BIOLOGY", "JOURNAL OF COMPUTER SCIENCE")
        boolean isAllCaps = text.equals(text.toUpperCase(Locale.ROOT)) && !text.equals(text.toLowerCase(Locale.ROOT));
        if (isAllCaps && text.length() <= 75) {
            return true;
        }
        // Small/normal font separated by noticeable whitespace from the first body line
        if (lineHeight <= medianHeight * 1.12f && gapToNext > medianHeight * 1.6f) {
            return true;
        }
        return false;
    }

    private static boolean isBodyHeading(@NonNull String text,
                                         @NonNull TextLine line,
                                         int medianHeight,
                                         int pageWidth,
                                         int gapToNext) {
        if (line.getHeight() >= (medianHeight * 1.20f) && line.getWidth() < (pageWidth * 0.88f)) {
            return true;
        }
        if (SECTION_HEADING_PATTERN.matcher(text).matches() && text.length() <= 90) {
            return true;
        }
        return false;
    }

    private static boolean isPublisherOrCopyright(@NonNull String text) {
        return ISBN_COPYRIGHT_PATTERN.matcher(text).find();
    }

    private static boolean isWatermarkOrDecorative(@NonNull String text, float confidence) {
        if (WATERMARK_PATTERN.matcher(text.trim()).matches()) {
            return true;
        }
        if (confidence < 0.35f && text.length() <= 4) {
            return true;
        }
        return false;
    }

    private static boolean isPageNumberBlock(@NonNull String text) {
        String trimmed = text.trim();
        if (trimmed.length() > 14) return false;
        return PAGE_NUMBER_PATTERN.matcher(trimmed).matches();
    }

    @NonNull
    public static String normalizeMarginText(@NonNull String text) {
        // Strip digits and extra spaces so "Chapter 4   12" and "Chapter 4   13" match across pages
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("\\d+", "")
                .replaceAll("[^a-z\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static List<LayoutSection> mergeParagraphLines(List<LayoutSection> sections) {
        List<LayoutSection> merged = new ArrayList<>();
        LayoutSection current = null;
        StringBuilder sb = new StringBuilder();
        int curL = 0, curT = 0, curR = 0, curB = 0;

        for (int i = 0; i < sections.size(); i++) {
            LayoutSection s = sections.get(i);

            if (current == null) {
                current = s;
                sb.append(s.text);
                curL = s.left;
                curT = s.top;
                curR = s.right;
                curB = s.bottom;
            } else if ((current.type == BlockType.MAIN_PARAGRAPH || current.type == BlockType.LIST_ITEM)
                    && s.type == BlockType.MAIN_PARAGRAPH
                    && s.column == current.column
                    && Math.abs(s.top - curB) < (s.getHeight() * 1.8f)) {
                // Merge continuation lines with hyphenation restoration
                String curText = sb.toString();
                if (curText.endsWith("-") && s.text.length() > 0 && Character.isLowerCase(s.text.charAt(0))) {
                    sb.setLength(sb.length() - 1);
                    sb.append(s.text);
                } else {
                    sb.append(" ").append(s.text);
                }
                curL = Math.min(curL, s.left);
                curT = Math.min(curT, s.top);
                curR = Math.max(curR, s.right);
                curB = Math.max(curB, s.bottom);
            } else {
                merged.add(new LayoutSection(
                        current.type, sb.toString().trim(), curL, curT, curR, curB, current.column, merged.size(), current.confidence
                ));
                current = s;
                sb = new StringBuilder(s.text);
                curL = s.left;
                curT = s.top;
                curR = s.right;
                curB = s.bottom;
            }
        }

        if (current != null) {
            merged.add(new LayoutSection(
                    current.type, sb.toString().trim(), curL, curT, curR, curB, current.column, merged.size(), current.confidence
            ));
        }

        return merged;
    }

    private static boolean isCaptionText(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.startsWith("fig.") || lower.startsWith("figure ")
                || lower.startsWith("تصویر") || lower.startsWith("شکل")
                || lower.startsWith("table ") || lower.startsWith("جدول");
    }

    @Nullable
    public static String extractPageNumber(@Nullable String text) {
        if (text == null) return null;
        Matcher m = PAGE_NUMBER_PATTERN.matcher(text.trim());
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }
}
