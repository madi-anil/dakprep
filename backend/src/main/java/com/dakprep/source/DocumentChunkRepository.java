package com.dakprep.source;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface DocumentChunkRepository extends JpaRepository<DocumentChunk, Long> {

    List<DocumentChunk> findBySourceIdOrderByChunkIndexAsc(Long sourceId);

    long countBySourceId(Long sourceId);

    List<DocumentChunk> findBySource_DocumentTitleIgnoreCaseAndPageNumberAndSupersededFalseOrderByChunkIndexAsc(
            String documentTitle,
            int pageNumber
    );

    @Query("""
            SELECT c FROM DocumentChunk c
            JOIN FETCH c.source s
            WHERE c.superseded = false
              AND LOWER(s.documentTitle) IN :titles
              AND c.pageNumber IN :pages
            ORDER BY c.chunkIndex ASC
            """)
    List<DocumentChunk> findActiveBySourceTitlesAndPages(
            @Param("titles") Collection<String> normalizedTitles,
            @Param("pages") Collection<Integer> pageNumbers
    );
}
