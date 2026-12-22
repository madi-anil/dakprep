package com.dakprep.ingest;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PdfTextChunkerTest {

    private final PdfTextChunker chunker = new PdfTextChunker();

    @Test
    void detectsClauseHeadingsAndCreatesSentenceAlignedOverlappingChunks() {
        String p1 = """
                CHAPTER 1
                Rule 12(1) Minimum Balance Requirement
                Every savings account must maintain the prescribed minimum balance. The rule applies to individual accounts opened at post offices. Annual interest is credited after the close of the financial year.
                """;
        String p2 = """
                Deposits and withdrawals are recorded electronically in CBS. A passbook must be presented for verification during manual updates. Any discrepancy must be reported immediately to the Postmaster.
                """;

        List<PdfTextChunker.ChunkDraft> chunks = chunker.chunk(
                List.of(new PdfTextChunker.PageText(1, p1), new PdfTextChunker.PageText(2, p2)),
                220,
                300,
                80
        );

        assertThat(chunks.size()).isGreaterThanOrEqualTo(2);
        assertThat(chunks.get(0).chunkIndex()).isEqualTo(0);
        assertThat(chunks.get(0).pageNumber()).isEqualTo(1);
        assertThat(chunks.get(0).clauseRef()).isEqualTo("CHAPTER 1");
        assertThat(chunks.get(0).chunkHash()).hasSize(64);
        assertThat(chunks.get(1).clauseRef()).isEqualTo("Rule 12(1)");
        // Overlap preserves at least one trailing sentence from chunk 0 inside chunk 1
        assertThat(chunks.get(1).content()).contains("Annual interest is credited after the close of the financial year.");
    }

    @Test
    void detectsHindiAndEnglishSentenceBoundaries() {
        String text = "Rule 5 General Conditions\n"
                + "First sentence in English. Second sentence in English? "
                + "डाकघर बचत खाता नियम। अगला वाक्य यहाँ है।";

        List<PdfTextChunker.ChunkDraft> chunks = chunker.chunk(
                List.of(new PdfTextChunker.PageText(3, text)),
                80,
                160,
                20
        );

        assertThat(chunks).isNotEmpty();
        assertThat(chunks.getFirst().pageNumber()).isEqualTo(3);
        assertThat(chunks.getFirst().clauseRef()).isEqualTo("Rule 5");
    }

    @Test
    void ignoresProseLinesStartingWithParenthesizedNumbersOrSentences() {
        assertThat(PdfTextChunker.detectClauseRef(
                "(7) For the purpose of acceptance of sureties in indemnity bond, the sureties shall be"
        )).isNull();
        assertThat(PdfTextChunker.detectClauseRef(
                "(14) NSS-87 and NSS-92 standing in any CBS post offices can be transferred to other CBS"
        )).isNull();
        assertThat(PdfTextChunker.detectClauseRef(
                "12. NOMINATION .................................... 42"
        )).isNull();
        assertThat(PdfTextChunker.detectClauseRef("Chapter 13 – National Savings Certificates")).isEqualTo("Chapter 13");
        assertThat(PdfTextChunker.detectClauseRef("12. NOMINATION")).isEqualTo("12. NOMINATION");
        assertThat(PdfTextChunker.detectClauseRef("123. Opening of Sukanya Samriddhi Account"))
                .isEqualTo("123. Opening of Sukanya Samriddhi Account");
        assertThat(PdfTextChunker.detectClauseRef("Rule 251")).isEqualTo("Rule 251");
        assertThat(PdfTextChunker.detectClauseRef("Appendix XXV")).isEqualTo("Appendix XXV");
    }

    @Test
    void ignoresGazetteRunningHeadersAndPrefersStatutoryHeadings() {
        // Gazette mastheads and running headers must NOT become clause_ref
        assertThat(PdfTextChunker.detectClauseRef("PART II — Section 1")).isNull();
        assertThat(PdfTextChunker.detectClauseRef("PART II—Section 3—Sub-section (i)")).isNull();
        assertThat(PdfTextChunker.detectClauseRef("PART II—Section 3—Sub-section (ii)")).isNull();
        assertThat(PdfTextChunker.detectClauseRef("[PART II—SEC. 3(ii)]")).isNull();
        assertThat(PdfTextChunker.detectClauseRef("2  THE GAZETTE OF INDIA : EXTRAORDINARY    [PART II—SEC. 3(i)]")).isNull();
        assertThat(PdfTextChunker.detectClauseRef("SEC. 1] THE GAZETTE OF INDIA EXTRAORDINARY 3")).isNull();
        assertThat(PdfTextChunker.detectClauseRef("1] THE GAZETTE OF INDIA EXTRAORDINARY 3")).isNull();
        assertThat(PdfTextChunker.detectClauseRef("भाग II—खण् ड 3—उप-खण्ड (ii)")).isNull();

        // Real statutory Section/Rule/Regulation/Schedule/Table headings DO match
        assertThat(PdfTextChunker.detectClauseRef("Section 9")).isEqualTo("Section 9");
        assertThat(PdfTextChunker.detectClauseRef("Regulation 118A")).isEqualTo("Regulation 118A");
        assertThat(PdfTextChunker.detectClauseRef("Rule 9")).isEqualTo("Rule 9");
        assertThat(PdfTextChunker.detectClauseRef("SCHEDULE III")).isEqualTo("SCHEDULE III");
        assertThat(PdfTextChunker.detectClauseRef("TABLE XIII")).isEqualTo("TABLE XIII");
        assertThat(PdfTextChunker.detectClauseRef("TABLE IV B")).isEqualTo("TABLE IV B");
        assertThat(PdfTextChunker.detectClauseRef("118A. India Post Global Express"))
                .isEqualTo("118A. India Post Global Express");

        // End-to-end chunking: Gazette running header on page 2 must NOT overwrite statutory heading from page 1
        String p1 = """
                PART II — Section 1
                THE GAZETTE OF INDIA EXTRAORDINARY
                Regulation 118A
                India Post Global Express shall be provided by the Department of Posts for time-bound delivery of documents and merchandise.
                """;
        String p2 = """
                2 THE GAZETTE OF INDIA : EXTRAORDINARY [PART II—SEC. 3(ii)]
                Volumetric weight in kilograms is calculated by dividing length times breadth times height in centimetres by five thousand.
                """;
        List<PdfTextChunker.ChunkDraft> chunks = chunker.chunk(
                List.of(new PdfTextChunker.PageText(1, p1), new PdfTextChunker.PageText(2, p2)),
                180,
                260,
                30
        );
        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allMatch(c -> "Regulation 118A".equals(c.clauseRef()));
        assertThat(chunks).noneMatch(c -> c.clauseRef() != null && c.clauseRef().startsWith("PART II"));
    }
}
