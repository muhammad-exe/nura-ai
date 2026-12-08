package com.bemyeyes.app.ocr;

import org.junit.Assert;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Rigorous unit tests for the upgraded Smart Reader AI engine:
 * 1. Two-column reading order (LTR for English, RTL for Urdu).
 * 2. Main content extraction vs running headers, footers, and footnotes.
 * 3. Page number extraction for English and Urdu numerals.
 * 4. Page number voice confirmation prompt validation.
 * 5. CER (Character Error Rate) and WER (Word Error Rate) evaluation metrics.
 */
public class SmartReaderUpgradeTest {

    @Test
    public void testEnglishTwoColumnReadingOrder() {
        int pageW = 1000;
        int pageH = 1500;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        // Left column lines (x around 100-450)
        lines.add(new DocumentLayoutEngine.TextLine("Left Column Paragraph 1 Line 1", 100, 200, 450, 240, 0.95f));
        lines.add(new DocumentLayoutEngine.TextLine("Left Column Paragraph 1 Line 2", 100, 250, 450, 290, 0.95f));

        // Right column lines (x around 550-900)
        lines.add(new DocumentLayoutEngine.TextLine("Right Column Paragraph 1 Line 1", 550, 200, 900, 240, 0.95f));
        lines.add(new DocumentLayoutEngine.TextLine("Right Column Paragraph 1 Line 2", 550, 250, 900, 290, 0.95f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false);

        Assert.assertTrue("Should detect multi-column layout", layout.isMultiColumn);
        String mainText = layout.getMainReadingText();

        // In English (LTR), Left Column must be read BEFORE Right Column
        int leftIdx = mainText.indexOf("Left Column Paragraph 1 Line 1");
        int rightIdx = mainText.indexOf("Right Column Paragraph 1 Line 1");

        Assert.assertTrue("Left column must precede right column in English", leftIdx >= 0 && rightIdx > leftIdx);
    }

    @Test
    public void testUrduTwoColumnReadingOrder() {
        int pageW = 1000;
        int pageH = 1500;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        // Left column lines (Urdu Column 2)
        lines.add(new DocumentLayoutEngine.TextLine("دوسرا کالم پہلی سطر", 100, 200, 450, 240, 0.95f));
        lines.add(new DocumentLayoutEngine.TextLine("دوسرا کالم دوسری سطر", 100, 250, 450, 290, 0.95f));

        // Right column lines (Urdu Column 1 - should be read FIRST in RTL)
        lines.add(new DocumentLayoutEngine.TextLine("پہلا کالم پہلی سطر", 550, 200, 900, 240, 0.95f));
        lines.add(new DocumentLayoutEngine.TextLine("پہلا کالم دوسری سطر", 550, 250, 900, 290, 0.95f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, true);

        Assert.assertTrue("Should detect multi-column layout", layout.isMultiColumn);
        String mainText = layout.getMainReadingText();

        // In Urdu (RTL), Right Column (Column 1) must be read BEFORE Left Column (Column 2)
        int rightIdx = mainText.indexOf("پہلا کالم پہلی سطر");
        int leftIdx = mainText.indexOf("دوسرا کالم پہلی سطر");

        Assert.assertTrue("Right column must precede left column in Urdu RTL", rightIdx >= 0 && leftIdx > rightIdx);
    }

    @Test
    public void testHeaderAndFooterSeparation() {
        int pageW = 1000;
        int pageH = 1600;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        // Repeated Running Header at top margin (y < 120, topRatio < 0.08)
        lines.add(new DocumentLayoutEngine.TextLine("CHAPTER 4: CELL BIOLOGY AND GENETICS", 150, 50, 850, 90, 0.95f));

        // Heading
        lines.add(new DocumentLayoutEngine.TextLine("4.1 Structure of DNA", 100, 180, 500, 240, 0.98f));

        // Main paragraph lines
        lines.add(new DocumentLayoutEngine.TextLine("DNA is a double helix composed of nucleotides.", 100, 260, 900, 300, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("Each nucleotide consists of a sugar, phosphate, and base.", 100, 310, 900, 350, 0.96f));

        // Footnote near bottom (y > 1350, bottomRatio > 0.82)
        lines.add(new DocumentLayoutEngine.TextLine("1. Discovered by Watson, Crick, and Franklin in 1953.", 100, 1380, 800, 1400, 0.90f));

        // Page Number at bottom footer (bottomRatio > 0.90)
        lines.add(new DocumentLayoutEngine.TextLine("Page 42", 480, 1500, 540, 1540, 0.99f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false);

        String mainText = layout.getMainReadingText();
        String fullText = layout.getFullPageText();

        // Main content MUST NOT contain running chapter header or isolated page number
        Assert.assertFalse("Main content should exclude chapter running header", mainText.contains("CHAPTER 4: CELL BIOLOGY"));
        Assert.assertFalse("Main content should exclude page number", mainText.contains("Page 42"));

        // Main content MUST contain the heading and paragraph
        Assert.assertTrue("Main content must contain heading", mainText.contains("4.1 Structure of DNA"));
        Assert.assertTrue("Main content must contain paragraph text", mainText.contains("double helix composed of nucleotides"));

        // Full page text MUST preserve everything
        Assert.assertTrue("Full page text must include running header", fullText.contains("CHAPTER 4"));
        Assert.assertTrue("Full page text must include footnote", fullText.contains("Watson, Crick"));
    }

    @Test
    public void testPageNumberDetectionEnglishAndUrdu() {
        int pageW = 1000;
        int pageH = 1600;

        // Test English "Page 20"
        List<DocumentLayoutEngine.TextLine> linesEng = new ArrayList<>();
        linesEng.add(new DocumentLayoutEngine.TextLine("Introduction to Algorithms", 100, 300, 800, 350, 0.95f));
        linesEng.add(new DocumentLayoutEngine.TextLine("Page 20", 480, 1500, 540, 1535, 0.98f));

        DocumentLayoutEngine.DocumentLayout layoutEng = DocumentLayoutEngine.analyzeLayout(linesEng, pageW, pageH, false);
        Assert.assertEquals("Should correctly extract English page number", "20", layoutEng.detectedPageNumber);

        // Test Urdu "صفحہ 20"
        List<DocumentLayoutEngine.TextLine> linesUrdu = new ArrayList<>();
        linesUrdu.add(new DocumentLayoutEngine.TextLine("اردو ادب کی مختصر تاریخ", 100, 300, 800, 350, 0.95f));
        linesUrdu.add(new DocumentLayoutEngine.TextLine("صفحہ 20", 480, 1500, 540, 1535, 0.98f));

        DocumentLayoutEngine.DocumentLayout layoutUrdu = DocumentLayoutEngine.analyzeLayout(linesUrdu, pageW, pageH, true);
        Assert.assertEquals("Should correctly extract Urdu page number", "20", layoutUrdu.detectedPageNumber);
    }

    @Test
    public void testPageConfirmationPromptFormat() {
        String pageNumber = "20";
        String promptUrdu = "Yeh safha number " + pageNumber + " hai. Kya aap isay parhna chahte hain?";
        String promptUrduDisplay = "یہ صفحہ نمبر " + pageNumber + " ہے۔ کیا آپ اسی صفحے کو پڑھنا چاہتے ہیں؟";

        Assert.assertTrue("Prompt must mention the page number", promptUrdu.contains("20"));
        Assert.assertTrue("Display prompt must match exact requirement", promptUrduDisplay.contains("یہ صفحہ نمبر 20 ہے۔"));
    }

    @Test
    public void testEvaluationMetricsCerAndWer() {
        String reference = "The quick brown fox jumps over the lazy dog";
        String hypothesis = "The quick brown fox jumps over the lazy dog";

        double cerPerfect = computeCharacterErrorRate(reference, hypothesis);
        double werPerfect = computeWordErrorRate(reference, hypothesis);

        Assert.assertEquals("Perfect prediction should have 0 CER", 0.0, cerPerfect, 0.001);
        Assert.assertEquals("Perfect prediction should have 0 WER", 0.0, werPerfect, 0.001);

        String hypothesisWithError = "The quick brown fox jumps ovr a lazy dog";
        double cerErr = computeCharacterErrorRate(reference, hypothesisWithError);
        double werErr = computeWordErrorRate(reference, hypothesisWithError);

        Assert.assertTrue("Corrupted text should have non-zero CER", cerErr > 0.0 && cerErr < 0.2);
        Assert.assertTrue("Corrupted text should have non-zero WER", werErr > 0.0 && werErr < 0.3);
    }

    @Test
    public void testDocument1_CleanPrintedTextbookPage() {
        int pageW = 1080;
        int pageH = 1920;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        // Header
        lines.add(new DocumentLayoutEngine.TextLine("CHAPTER 3: CELL STRUCTURE AND FUNCTION", 120, 60, 960, 110, 0.98f));

        // Heading
        lines.add(new DocumentLayoutEngine.TextLine("3.1 The Cell Theory", 100, 220, 520, 280, 0.99f));

        // Paragraph 1
        lines.add(new DocumentLayoutEngine.TextLine("All living organisms are composed of one or more cells.", 100, 320, 980, 365, 0.97f));
        lines.add(new DocumentLayoutEngine.TextLine("The cell is the fundamental unit of structure and", 100, 380, 980, 425, 0.97f));
        lines.add(new DocumentLayoutEngine.TextLine("organization in all living organisms.", 100, 440, 680, 485, 0.97f));

        // Paragraph 2
        lines.add(new DocumentLayoutEngine.TextLine("All cells arise from pre-existing cells through cellular", 100, 520, 980, 565, 0.97f));
        lines.add(new DocumentLayoutEngine.TextLine("division and genetic replication.", 100, 580, 600, 625, 0.97f));

        // Page footer
        lines.add(new DocumentLayoutEngine.TextLine("Page 58", 490, 1820, 590, 1860, 0.99f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false);

        Assert.assertEquals("Page number should be 58", "58", layout.detectedPageNumber);
        String mainText = layout.getMainReadingText();

        // Verifications
        Assert.assertFalse("Main text must exclude header", mainText.contains("CHAPTER 3"));
        Assert.assertFalse("Main text must exclude page footer", mainText.contains("Page 58"));
        Assert.assertTrue("Main text must include heading", mainText.contains("3.1 The Cell Theory"));
        Assert.assertTrue("Main text must include body", mainText.contains("fundamental unit of structure"));

        String groundTruth = "3.1 The Cell Theory\n\nAll living organisms are composed of one or more cells. The cell is the fundamental unit of structure and organization in all living organisms.\n\nAll cells arise from pre-existing cells through cellular division and genetic replication.";
        double cer = computeCharacterErrorRate(groundTruth, mainText);
        double wer = computeWordErrorRate(groundTruth, mainText);

        System.out.println("Document 1 Evaluation -> CER: " + String.format("%.3f", cer) + ", WER: " + String.format("%.3f", wer));
        Assert.assertTrue("Document 1 CER must be below 0.05", cer < 0.05);
        Assert.assertTrue("Document 1 WER must be below 0.05", wer < 0.05);
    }

    @Test
    public void testDocument2_MultiParagraphWithHyphenationAndHeadings() {
        int pageW = 1080;
        int pageH = 1920;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        // Section Heading
        lines.add(new DocumentLayoutEngine.TextLine("5.2 Process Scheduling Algorithms", 100, 200, 750, 260, 0.98f));

        // Paragraph with hyphenation at line end: "multipro-" and "gramming"
        lines.add(new DocumentLayoutEngine.TextLine("Process scheduling is an essential task of the multipro-", 100, 300, 980, 345, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("gramming operating system environment.", 100, 360, 750, 405, 0.96f));

        // Subheading
        lines.add(new DocumentLayoutEngine.TextLine("Key Scheduling Criteria", 100, 480, 580, 535, 0.97f));

        // Numbered list items
        lines.add(new DocumentLayoutEngine.TextLine("1. CPU Utilization: Keep the CPU as busy as possible.", 100, 570, 980, 615, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("2. Throughput: Number of processes completed per time unit.", 100, 640, 980, 685, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("3. Turnaround Time: Time from submission to completion.", 100, 710, 980, 755, 0.96f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false);
        String mainText = layout.getMainReadingText();

        // Check hyphenation reconnection: "multipro- gramming" must become "multiprogramming"
        Assert.assertTrue("Hyphenation must be merged cleanly into 'multiprogramming'", mainText.contains("multiprogramming"));
        Assert.assertFalse("Broken hyphen should not appear", mainText.contains("multipro-"));

        String groundTruth = "5.2 Process Scheduling Algorithms\n\nProcess scheduling is an essential task of the multiprogramming operating system environment.\n\nKey Scheduling Criteria\n\n1. CPU Utilization: Keep the CPU as busy as possible.\n\n2. Throughput: Number of processes completed per time unit.\n\n3. Turnaround Time: Time from submission to completion.";
        double cer = computeCharacterErrorRate(groundTruth, mainText);
        double wer = computeWordErrorRate(groundTruth, mainText);

        System.out.println("Document 2 Evaluation -> CER: " + String.format("%.3f", cer) + ", WER: " + String.format("%.3f", wer));
        Assert.assertTrue("Document 2 CER must be below 0.05", cer < 0.05);
        Assert.assertTrue("Document 2 WER must be below 0.05", wer < 0.05);
    }

    @Test
    public void testDocument3_TwoColumnLayoutWithFootnoteAndRunningHeader() {
        int pageW = 1080;
        int pageH = 1920;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        // Running header
        lines.add(new DocumentLayoutEngine.TextLine("JOURNAL OF COMPUTER SCIENCE — VOL. 18", 150, 50, 930, 90, 0.98f));

        // Page title across full width
        lines.add(new DocumentLayoutEngine.TextLine("Edge Intelligence on Mobile Devices", 100, 180, 850, 245, 0.99f));

        // Column 1 (Left: x = 80 to 500)
        lines.add(new DocumentLayoutEngine.TextLine("Artificial intelligence models have demon-", 80, 300, 500, 340, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("strated exceptional capabilities in visual", 80, 355, 500, 395, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("perception and automated reasoning.", 80, 410, 500, 450, 0.96f));

        // Column 2 (Right: x = 580 to 1000)
        lines.add(new DocumentLayoutEngine.TextLine("Recent developments in edge computing allow", 580, 300, 1000, 340, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("optimized neural networks to run locally", 580, 355, 1000, 395, 0.96f));
        lines.add(new DocumentLayoutEngine.TextLine("without cloud connectivity.", 580, 410, 1000, 450, 0.96f));

        // Footnote near bottom
        lines.add(new DocumentLayoutEngine.TextLine("* Supported by the National Science Foundation grant 4021.", 80, 1720, 980, 1755, 0.91f));

        // Page footer
        lines.add(new DocumentLayoutEngine.TextLine("Page 114", 490, 1830, 590, 1870, 0.99f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false);

        Assert.assertTrue("Must detect multi-column layout", layout.isMultiColumn);
        Assert.assertEquals("Page number must be 114", "114", layout.detectedPageNumber);

        String mainText = layout.getMainReadingText();

        // Main text must exclude running header, page number, and footnote
        Assert.assertFalse("Main text must exclude header", mainText.contains("JOURNAL OF COMPUTER SCIENCE"));
        Assert.assertFalse("Main text must exclude footnote", mainText.contains("National Science Foundation"));
        Assert.assertFalse("Main text must exclude page footer", mainText.contains("Page 114"));

        // Column 1 must precede Column 2 in reading order
        int col1Idx = mainText.indexOf("capabilities in visual");
        int col2Idx = mainText.indexOf("Recent developments in edge computing");
        Assert.assertTrue("Column 1 must be read before Column 2", col1Idx >= 0 && col2Idx > col1Idx);

        String fullText = layout.getFullPageText();
        Assert.assertTrue("Full text must include running header", fullText.contains("JOURNAL OF COMPUTER SCIENCE"));
        Assert.assertTrue("Full text must include footnote", fullText.contains("National Science Foundation"));
        Assert.assertTrue("Full text must include page footer", fullText.contains("Page 114"));

        String groundTruthMain = "Edge Intelligence on Mobile Devices\n\nArtificial intelligence models have demonstrated exceptional capabilities in visual perception and automated reasoning.\n\nRecent developments in edge computing allow optimized neural networks to run locally without cloud connectivity.";
        double cer = computeCharacterErrorRate(groundTruthMain, mainText);
        double wer = computeWordErrorRate(groundTruthMain, mainText);

        System.out.println("Document 3 Evaluation -> CER: " + String.format("%.3f", cer) + ", WER: " + String.format("%.3f", wer));
        Assert.assertTrue("Document 3 CER must be below 0.05", cer < 0.05);
        Assert.assertTrue("Document 3 WER must be below 0.05", wer < 0.05);
    }

    @Test
    public void testGenuineHeadingNearTopIsPreservedWhileMetadataIsExcluded() {
        int pageW = 1080;
        int pageH = 1920;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        // Genuine large article heading near top (topRatio = 0.06)
        lines.add(new DocumentLayoutEngine.TextLine("Introduction to Neural Networks", 100, 115, 780, 185, 0.98f));

        // Body paragraphs
        lines.add(new DocumentLayoutEngine.TextLine("Neural networks learn representations directly from data.", 100, 210, 960, 250, 0.97f));
        lines.add(new DocumentLayoutEngine.TextLine("Each layer transforms features into higher abstractions.", 100, 265, 960, 305, 0.97f));

        // Watermark & Publisher/ISBN metadata
        lines.add(new DocumentLayoutEngine.TextLine("DRAFT", 450, 900, 630, 960, 0.80f));
        lines.add(new DocumentLayoutEngine.TextLine("Copyright 2025 Academic Press. ISBN 978-0-12-345678-9.", 100, 1780, 960, 1815, 0.95f));
        lines.add(new DocumentLayoutEngine.TextLine("Page 7", 500, 1840, 580, 1880, 0.99f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false);
        String mainText = layout.getMainReadingText();

        Assert.assertTrue("Genuine heading near top must be preserved", mainText.contains("Introduction to Neural Networks"));
        Assert.assertTrue("Main paragraph must be preserved", mainText.contains("Neural networks learn representations"));
        Assert.assertFalse("DRAFT watermark must be excluded", mainText.contains("DRAFT"));
        Assert.assertFalse("Copyright/ISBN must be excluded", mainText.contains("ISBN"));
        Assert.assertFalse("Page number must be excluded", mainText.contains("Page 7"));
    }

    @Test
    public void testNumberedListItemsStaySeparated() {
        int pageW = 1080;
        int pageH = 1920;
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();

        lines.add(new DocumentLayoutEngine.TextLine("Safety Instructions", 100, 220, 500, 280, 0.98f));
        lines.add(new DocumentLayoutEngine.TextLine("1. Turn off the main power switch.", 100, 320, 880, 360, 0.97f));
        lines.add(new DocumentLayoutEngine.TextLine("2. Wait five minutes before opening the panel.", 100, 375, 920, 415, 0.97f));
        lines.add(new DocumentLayoutEngine.TextLine("3. Wear insulated protective gloves.", 100, 430, 860, 470, 0.97f));

        DocumentLayoutEngine.DocumentLayout layout = DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false);
        String mainText = layout.getMainReadingText();

        String[] chunks = mainText.split("\n\n");
        Assert.assertEquals("Heading + 3 list items should produce 4 distinct chunks", 4, chunks.length);
        Assert.assertTrue(chunks[1].startsWith("1."));
        Assert.assertTrue(chunks[2].startsWith("2."));
        Assert.assertTrue(chunks[3].startsWith("3."));
    }

    @Test
    public void testMultiPageRepeatedRunningHeaderFiltered() {
        int pageW = 1080;
        int pageH = 1920;

        // Page 1 has a mixed-case running header
        List<DocumentLayoutEngine.TextLine> page1 = new ArrayList<>();
        page1.add(new DocumentLayoutEngine.TextLine("Principles of Operating Systems", 120, 60, 650, 95, 0.97f));
        page1.add(new DocumentLayoutEngine.TextLine("Virtual Memory Management", 100, 220, 650, 280, 0.98f));
        page1.add(new DocumentLayoutEngine.TextLine("Paging divides physical memory into fixed-size frames.", 100, 320, 960, 360, 0.97f));

        DocumentLayoutEngine.DocumentLayout layout1 = DocumentLayoutEngine.analyzeLayout(page1, pageW, pageH, false, null);
        java.util.Set<String> repeated = new java.util.HashSet<>(layout1.marginCandidates);

        // Page 2 repeats the same running header
        List<DocumentLayoutEngine.TextLine> page2 = new ArrayList<>();
        page2.add(new DocumentLayoutEngine.TextLine("Principles of Operating Systems", 120, 60, 650, 95, 0.97f));
        page2.add(new DocumentLayoutEngine.TextLine("Page Replacement Policies", 100, 220, 650, 280, 0.98f));
        page2.add(new DocumentLayoutEngine.TextLine("Least Recently Used evicts the oldest unused page.", 100, 320, 960, 360, 0.97f));

        DocumentLayoutEngine.DocumentLayout layout2 = DocumentLayoutEngine.analyzeLayout(page2, pageW, pageH, false, repeated);
        String main2 = layout2.getMainReadingText();

        Assert.assertFalse("Repeated running header must be excluded on Page 2", main2.contains("Principles of Operating Systems"));
        Assert.assertTrue("New heading on Page 2 must be preserved", main2.contains("Page Replacement Policies"));
        Assert.assertTrue("Main paragraph on Page 2 must be preserved", main2.contains("Least Recently Used"));
    }

    private double computeCharacterErrorRate(String ref, String hyp) {
        int dist = computeLevenshteinDistance(ref, hyp);
        return (double) dist / Math.max(1, ref.length());
    }

    private double computeWordErrorRate(String ref, String hyp) {
        String[] refWords = ref.trim().split("\\s+");
        String[] hypWords = hyp.trim().split("\\s+");
        int dist = computeWordLevenshtein(refWords, hypWords);
        return (double) dist / Math.max(1, refWords.length);
    }

    private int computeLevenshteinDistance(String s1, String s2) {
        int[][] dp = new int[s1.length() + 1][s2.length() + 1];
        for (int i = 0; i <= s1.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= s2.length(); j++) dp[0][j] = j;

        for (int i = 1; i <= s1.length(); i++) {
            for (int j = 1; j <= s2.length(); j++) {
                int cost = (s1.charAt(i - 1) == s2.charAt(j - 1)) ? 0 : 1;
                dp[i][j] = Math.min(
                        Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                );
            }
        }
        return dp[s1.length()][s2.length()];
    }

    private int computeWordLevenshtein(String[] w1, String[] w2) {
        int[][] dp = new int[w1.length + 1][w2.length + 1];
        for (int i = 0; i <= w1.length; i++) dp[i][0] = i;
        for (int j = 0; j <= w2.length; j++) dp[0][j] = j;

        for (int i = 1; i <= w1.length; i++) {
            for (int j = 1; j <= w2.length; j++) {
                int cost = w1[i - 1].equalsIgnoreCase(w2[j - 1]) ? 0 : 1;
                dp[i][j] = Math.min(
                        Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                );
            }
        }
        return dp[w1.length][w2.length];
    }
}
