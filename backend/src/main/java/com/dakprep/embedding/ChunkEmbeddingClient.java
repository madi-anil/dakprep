package com.dakprep.embedding;

import java.util.List;

public interface ChunkEmbeddingClient {

    List<float[]> embedDocuments(List<String> texts);

    float[] embedQuery(String query);

    String modelName();

    String modelVersion();

    int dimensions();
}
