package com.dakprep.draft;

import com.dakprep.ai.AiProviderProperties;
import com.dakprep.embedding.ChunkEmbeddingClient;
import com.dakprep.embedding.EmbeddingProperties;
import com.dakprep.embedding.VectorSearchService;
import com.dakprep.fact.VerifiedFactRepository;
import com.dakprep.ingest.PdfIngestionService;
import com.dakprep.question.ExamTrack;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionRepository;
import com.dakprep.question.ReadingLevel;
import com.dakprep.source.SourceDocument;
import com.dakprep.source.SourceDocumentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class McqDraftServiceTest {

    @Test
    void generateDraftIsNotTransactionalAndRunsHttpCallsOutsideTransaction() throws Exception {
        Method method = McqDraftService.class.getMethod("generateDraft", DraftMcqRequest.class);
        assertThat(method.getAnnotation(Transactional.class)).isNull();
        assertThat(McqDraftService.class.getAnnotation(Transactional.class)).isNull();

        SourceDocumentRepository sourceRepo = mock(SourceDocumentRepository.class);
        VerifiedFactRepository factRepo = mock(VerifiedFactRepository.class);
        QuestionRepository questionRepo = mock(QuestionRepository.class);
        VectorSearchService vectorSearch = mock(VectorSearchService.class);
        ChatModel chatModel = mock(ChatModel.class);
        ChunkEmbeddingClient embeddingClient = mock(ChunkEmbeddingClient.class);

        SourceDocument source = new SourceDocument(
                PdfIngestionService.ACTIVE_SOURCE_FILE,
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246"
        );
        ReflectionTestUtils.setField(source, "id", 1L);
        when(sourceRepo.findAll()).thenReturn(List.of(source));

        VectorSearchService.ChunkSearchHit hit = new VectorSearchService.ChunkSearchHit(
                47L, 46, 43, "12. Nomination", 0.2, 0.8,
                "The nomination takes effect from the date on which it is entered in Finacle CBS."
        );
        when(vectorSearch.searchTopK(any(), any(), anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(List.of(hit));

        AtomicBoolean insideTx = new AtomicBoolean(false);
        AtomicInteger txExecutions = new AtomicInteger(0);
        TransactionOperations txOps = new TransactionOperations() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                txExecutions.incrementAndGet();
                insideTx.set(true);
                try {
                    return action.doInTransaction(new SimpleTransactionStatus());
                } finally {
                    insideTx.set(false);
                }
            }
        };

        when(embeddingClient.modelName()).thenReturn("gemini-embedding-001");
        when(embeddingClient.modelVersion()).thenReturn("v1");
        when(embeddingClient.dimensions()).thenReturn(768);
        when(embeddingClient.embedQuery(anyString())).thenAnswer(inv -> {
            assertThat(insideTx.get()).as("embedQuery must NOT execute inside DB transaction").isFalse();
            return new float[]{0.1f, 0.2f};
        });

        String modelJson = """
                {
                  "status": "ok",
                  "stem": "When does a nomination take effect in Finacle CBS?",
                  "options": [
                    {"label": "A", "text": "Date of entry", "isCorrect": true, "explanation": "Matches clause 12."},
                    {"label": "B", "text": "End of year", "isCorrect": false, "explanation": "Incorrect."},
                    {"label": "C", "text": "Next month", "isCorrect": false, "explanation": "Incorrect."},
                    {"label": "D", "text": "After maturity", "isCorrect": false, "explanation": "Incorrect."}
                  ],
                  "citationChunkId": 47,
                  "citationClause": "12. Nomination"
                }
                """;
        when(chatModel.call(any(Prompt.class))).thenAnswer(inv -> {
            assertThat(insideTx.get()).as("chatModel.call must NOT execute inside DB transaction").isFalse();
            return new ChatResponse(List.of(new Generation(new AssistantMessage(modelJson))));
        });

        when(questionRepo.save(any(Question.class))).thenAnswer(inv -> {
            assertThat(insideTx.get()).as("questionRepository.save SHOULD execute inside DB transaction").isTrue();
            Question q = inv.getArgument(0);
            ReflectionTestUtils.setField(q, "id", 55L);
            return q;
        });

        McqDraftService service = new McqDraftService(
                sourceRepo,
                factRepo,
                questionRepo,
                vectorSearch,
                new McqDraftValidator(new ObjectMapper()),
                new AiProviderProperties("gemini"),
                new EmbeddingProperties("gemini-embedding-001", "v1", 768, 50),
                singleProvider(chatModel),
                singleProvider(embeddingClient),
                singleProvider(txOps),
                ""
        );

        DraftMcqResponse response = service.generateDraft(new DraftMcqRequest(
                "nomination effect date",
                Set.of(ExamTrack.PA_SA),
                null,
                LanguageCode.EN,
                1,
                ReadingLevel.SIMPLE,
                null,
                5
        ));

        assertThat(response.questionId()).isEqualTo(55L);
        assertThat(response.citationPage()).isEqualTo(43);
        assertThat(txExecutions.get()).isEqualTo(1);
    }

    @Test
    void retriesOnceOnMalformedJsonAndSucceedsOnSecondAttempt() {
        SourceDocumentRepository sourceRepo = mock(SourceDocumentRepository.class);
        VerifiedFactRepository factRepo = mock(VerifiedFactRepository.class);
        QuestionRepository questionRepo = mock(QuestionRepository.class);
        VectorSearchService vectorSearch = mock(VectorSearchService.class);
        ChatModel chatModel = mock(ChatModel.class);
        ChunkEmbeddingClient embeddingClient = mock(ChunkEmbeddingClient.class);

        SourceDocument source = new SourceDocument(
                PdfIngestionService.ACTIVE_SOURCE_FILE,
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246"
        );
        ReflectionTestUtils.setField(source, "id", 1L);
        when(sourceRepo.findAll()).thenReturn(List.of(source));
        when(vectorSearch.searchTopK(any(), any(), anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(List.of(new VectorSearchService.ChunkSearchHit(
                        47L, 46, 43, "12. Nomination", 0.2, 0.8,
                        "The nomination takes effect from the date on which it is entered in Finacle CBS.")));
        when(embeddingClient.modelName()).thenReturn("gemini-embedding-001");
        when(embeddingClient.modelVersion()).thenReturn("v1");
        when(embeddingClient.dimensions()).thenReturn(768);
        when(embeddingClient.embedQuery(anyString())).thenReturn(new float[]{0.1f, 0.2f});

        String validJson = """
                {
                  "status": "ok",
                  "stem": "When does a nomination take effect?",
                  "options": [
                    {"label": "A", "text": "Date of entry", "isCorrect": true, "explanation": "Matches clause 12."},
                    {"label": "B", "text": "End of year", "isCorrect": false, "explanation": "Incorrect."},
                    {"label": "C", "text": "Next month", "isCorrect": false, "explanation": "Incorrect."},
                    {"label": "D", "text": "After maturity", "isCorrect": false, "explanation": "Incorrect."}
                  ],
                  "citationChunkId": 47,
                  "citationClause": "12. Nomination"
                }
                """;
        AtomicInteger callCount = new AtomicInteger(0);
        when(chatModel.call(any(Prompt.class))).thenAnswer(inv -> {
            int n = callCount.incrementAndGet();
            String body = (n == 1) ? "{\"status\":\"ok\",\"stem\":\"broken\"]" : validJson;
            return new ChatResponse(List.of(new Generation(new AssistantMessage(body))));
        });
        when(questionRepo.save(any(Question.class))).thenAnswer(inv -> {
            Question q = inv.getArgument(0);
            ReflectionTestUtils.setField(q, "id", 56L);
            return q;
        });

        McqDraftService service = new McqDraftService(
                sourceRepo, factRepo, questionRepo, vectorSearch,
                new McqDraftValidator(new ObjectMapper()),
                new AiProviderProperties("gemini"),
                new EmbeddingProperties("gemini-embedding-001", "v1", 768, 50),
                singleProvider(chatModel), singleProvider(embeddingClient), null, ""
        );

        DraftMcqResponse response = service.generateDraft(new DraftMcqRequest(
                "nomination effect date", Set.of(ExamTrack.PA_SA), null,
                LanguageCode.EN, 1, ReadingLevel.SIMPLE, null, 5
        ));

        assertThat(response.questionId()).isEqualTo(56L);
        assertThat(callCount.get()).isEqualTo(2);
    }

    @Test
    void doesNotRetryOnDomainOrCitationValidationFailure() {
        SourceDocumentRepository sourceRepo = mock(SourceDocumentRepository.class);
        VerifiedFactRepository factRepo = mock(VerifiedFactRepository.class);
        QuestionRepository questionRepo = mock(QuestionRepository.class);
        VectorSearchService vectorSearch = mock(VectorSearchService.class);
        ChatModel chatModel = mock(ChatModel.class);
        ChunkEmbeddingClient embeddingClient = mock(ChunkEmbeddingClient.class);

        SourceDocument source = new SourceDocument(
                PdfIngestionService.ACTIVE_SOURCE_FILE,
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246"
        );
        ReflectionTestUtils.setField(source, "id", 1L);
        when(sourceRepo.findAll()).thenReturn(List.of(source));
        when(vectorSearch.searchTopK(any(), any(), anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(List.of(new VectorSearchService.ChunkSearchHit(
                        47L, 46, 43, "12. Nomination", 0.2, 0.8,
                        "The nomination takes effect from the date on which it is entered in Finacle CBS.")));
        when(embeddingClient.modelName()).thenReturn("gemini-embedding-001");
        when(embeddingClient.modelVersion()).thenReturn("v1");
        when(embeddingClient.dimensions()).thenReturn(768);
        when(embeddingClient.embedQuery(anyString())).thenReturn(new float[]{0.1f, 0.2f});

        String badCitationJson = """
                {
                  "status": "ok",
                  "stem": "When does a nomination take effect?",
                  "options": [
                    {"label": "A", "text": "Date of entry", "isCorrect": true, "explanation": "Matches clause 12."},
                    {"label": "B", "text": "End of year", "isCorrect": false, "explanation": "Incorrect."},
                    {"label": "C", "text": "Next month", "isCorrect": false, "explanation": "Incorrect."},
                    {"label": "D", "text": "After maturity", "isCorrect": false, "explanation": "Incorrect."}
                  ],
                  "citationChunkId": 9999,
                  "citationClause": "12. Nomination"
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(badCitationJson)))));

        McqDraftService service = new McqDraftService(
                sourceRepo, factRepo, questionRepo, vectorSearch,
                new McqDraftValidator(new ObjectMapper()),
                new AiProviderProperties("gemini"),
                new EmbeddingProperties("gemini-embedding-001", "v1", 768, 50),
                singleProvider(chatModel), singleProvider(embeddingClient), null, ""
        );

        assertThatThrownBy(() -> service.generateDraft(new DraftMcqRequest(
                "nomination effect date", Set.of(ExamTrack.PA_SA), null,
                LanguageCode.EN, 1, ReadingLevel.SIMPLE, null, 5
        ))).isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(MalformedMcqJsonException.class)
                .hasMessageContaining("citationChunkId 9999");

        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    void shufflesOptionsOnSaveAndPreservesTextExplanationAndCorrectOption() {
        SourceDocumentRepository sourceRepo = mock(SourceDocumentRepository.class);
        VerifiedFactRepository factRepo = mock(VerifiedFactRepository.class);
        QuestionRepository questionRepo = mock(QuestionRepository.class);
        VectorSearchService vectorSearch = mock(VectorSearchService.class);
        ChatModel chatModel = mock(ChatModel.class);
        ChunkEmbeddingClient embeddingClient = mock(ChunkEmbeddingClient.class);

        SourceDocument source = new SourceDocument(
                PdfIngestionService.ACTIVE_SOURCE_FILE,
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246"
        );
        ReflectionTestUtils.setField(source, "id", 1L);
        when(sourceRepo.findAll()).thenReturn(List.of(source));
        when(vectorSearch.searchTopK(any(), any(), anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(List.of(new VectorSearchService.ChunkSearchHit(
                        47L, 46, 43, "12. Nomination", 0.2, 0.8,
                        "The nomination takes effect from the date on which it is entered in Finacle CBS.")));
        when(embeddingClient.modelName()).thenReturn("gemini-embedding-001");
        when(embeddingClient.modelVersion()).thenReturn("v1");
        when(embeddingClient.dimensions()).thenReturn(768);
        when(embeddingClient.embedQuery(anyString())).thenReturn(new float[]{0.1f, 0.2f});

        String modelJson = """
                {
                  "status": "ok",
                  "stem": "When does a nomination take effect?",
                  "options": [
                    {"label": "A", "text": "Submission date", "isCorrect": false, "explanation": "Exp A: submission is wrong."},
                    {"label": "B", "text": "Date of entry in Finacle CBS", "isCorrect": true, "explanation": "Exp B: entry date is right."},
                    {"label": "C", "text": "Supervisor approval date", "isCorrect": false, "explanation": "Exp C: supervisor date is wrong."},
                    {"label": "D", "text": "Passbook printing date", "isCorrect": false, "explanation": "Exp D: printing date is wrong."}
                  ],
                  "citationChunkId": 47,
                  "citationClause": "12. Nomination"
                }
                """;
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(modelJson)))));

        AtomicReference<Question> savedRef = new AtomicReference<>();
        when(questionRepo.save(any(Question.class))).thenAnswer(inv -> {
            Question q = inv.getArgument(0);
            ReflectionTestUtils.setField(q, "id", 77L);
            savedRef.set(q);
            return q;
        });

        McqDraftService service = new McqDraftService(
                sourceRepo, factRepo, questionRepo, vectorSearch,
                new McqDraftValidator(new ObjectMapper()),
                new AiProviderProperties("gemini"),
                new EmbeddingProperties("gemini-embedding-001", "v1", 768, 50),
                singleProvider(chatModel), singleProvider(embeddingClient), null, ""
        );
        // Seed 42 moves the original B (correct) away from B while keeping text+explanation+isCorrect paired
        Random seeded = new Random(42L);
        ReflectionTestUtils.setField(service, "shuffleRandom", seeded);

        DraftMcqResponse response = service.generateDraft(new DraftMcqRequest(
                "nomination effect date", Set.of(ExamTrack.PA_SA), null,
                LanguageCode.EN, 1, ReadingLevel.SIMPLE, null, 5
        ));

        Map<String, String> expectedExplanations = Map.of(
                "Submission date", "Exp A: submission is wrong.",
                "Date of entry in Finacle CBS", "Exp B: entry date is right.",
                "Supervisor approval date", "Exp C: supervisor date is wrong.",
                "Passbook printing date", "Exp D: printing date is wrong."
        );

        List<DraftMcqResponse.DraftOptionDto> dtoOptions = response.options();
        assertThat(dtoOptions).extracting(DraftMcqResponse.DraftOptionDto::label)
                .containsExactly(OptionLabel.A, OptionLabel.B, OptionLabel.C, OptionLabel.D);
        assertThat(dtoOptions.stream().filter(DraftMcqResponse.DraftOptionDto::isCorrect).count()).isEqualTo(1);
        for (DraftMcqResponse.DraftOptionDto dto : dtoOptions) {
            assertThat(dto.explanation()).isEqualTo(expectedExplanations.get(dto.text()));
            assertThat(dto.isCorrect()).isEqualTo(dto.text().equals("Date of entry in Finacle CBS"));
        }

        // Saved entity matches response order and pairings
        Question saved = savedRef.get();
        assertThat(saved.getOptions()).hasSize(4);
        for (QuestionOption opt : saved.getOptions()) {
            assertThat(opt.getExplanation()).isEqualTo(expectedExplanations.get(opt.getOptionText()));
            assertThat(opt.isCorrect()).isEqualTo(opt.getOptionText().equals("Date of entry in Finacle CBS"));
        }

        // Verify distribution covers all four labels A/B/C/D across seeded shuffles
        List<GeneratedMcqPayload.GeneratedOption> baseOptions = List.of(
                new GeneratedMcqPayload.GeneratedOption(OptionLabel.A, "t1", false, "e1"),
                new GeneratedMcqPayload.GeneratedOption(OptionLabel.B, "t2", true, "e2"),
                new GeneratedMcqPayload.GeneratedOption(OptionLabel.C, "t3", false, "e3"),
                new GeneratedMcqPayload.GeneratedOption(OptionLabel.D, "t4", false, "e4")
        );
        Map<OptionLabel, Integer> correctDist = new EnumMap<>(OptionLabel.class);
        Random distRng = new Random(12345L);
        for (int i = 0; i < 100; i++) {
            List<GeneratedMcqPayload.GeneratedOption> out = McqDraftService.shuffleOptions(baseOptions, distRng);
            OptionLabel correctLabel = out.stream()
                    .filter(GeneratedMcqPayload.GeneratedOption::isCorrect)
                    .findFirst()
                    .orElseThrow()
                    .label();
            correctDist.merge(correctLabel, 1, Integer::sum);
        }
        assertThat(correctDist.keySet()).containsExactlyInAnyOrder(OptionLabel.A, OptionLabel.B, OptionLabel.C, OptionLabel.D);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> singleProvider(T instance) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(instance);
        return provider;
    }
}
