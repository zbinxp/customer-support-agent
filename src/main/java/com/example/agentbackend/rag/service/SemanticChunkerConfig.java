package com.example.agentbackend.rag.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "agent.rag.chunking.semantic")
public class SemanticChunkerConfig {

    private int minChunkSize = 200;
    private int maxChunkSize = 1500;
    private double similarityThreshold = 0.65;
    private int sectionMaxChars = 2000;

    public int getMinChunkSize() {
        return minChunkSize;
    }

    public void setMinChunkSize(int minChunkSize) {
        this.minChunkSize = minChunkSize;
    }

    public int getMaxChunkSize() {
        return maxChunkSize;
    }

    public void setMaxChunkSize(int maxChunkSize) {
        this.maxChunkSize = maxChunkSize;
    }

    public double getSimilarityThreshold() {
        return similarityThreshold;
    }

    public void setSimilarityThreshold(double similarityThreshold) {
        this.similarityThreshold = similarityThreshold;
    }

    public int getSectionMaxChars() {
        return sectionMaxChars;
    }

    public void setSectionMaxChars(int sectionMaxChars) {
        this.sectionMaxChars = sectionMaxChars;
    }
}
