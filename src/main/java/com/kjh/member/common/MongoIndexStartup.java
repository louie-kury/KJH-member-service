package com.kjh.member.common;

import java.util.List;
import org.bson.Document;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.index.IndexOperations;

public final class MongoIndexStartup {

    private MongoIndexStartup() {
    }

    public static void ensure(IndexOperations indexes, IndexDefinition definition) {
        Document document = new Document("key", definition.getIndexKeys());
        document.putAll(definition.getIndexOptions());
        IndexInfo required = IndexInfo.indexInfoOf(document);
        List<IndexInfo> actual = indexes.getIndexInfo();
        if (actual.stream().noneMatch(index -> required.getName().equals(index.getName()))) {
            indexes.createIndex(definition);
            actual = indexes.getIndexInfo();
        }
        if (!actual.contains(required)) {
            throw new IllegalStateException("Required Mongo index is missing or incompatible: " + required.getName());
        }
    }
}
