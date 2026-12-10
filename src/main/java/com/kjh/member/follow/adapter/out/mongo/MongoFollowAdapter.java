package com.kjh.member.follow.adapter.out.mongo;

import com.kjh.member.common.MongoIndexStartup;
import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.domain.model.FollowSlice;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class MongoFollowAdapter implements FollowStorePort, InitializingBean {

    private final MongoTemplate mongo;

    public MongoFollowAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void afterPropertiesSet() {
        MongoIndexStartup.ensure("uk_follow_pair", () -> mongo.indexOps(FollowDocument.class).createIndex(new Index()
                .on("followerId", Sort.Direction.ASC).on("followingId", Sort.Direction.ASC)
                .unique().named("uk_follow_pair")));
        MongoIndexStartup.ensure("ix_follow_following_page", () -> mongo.indexOps(FollowDocument.class).createIndex(new Index()
                .on("followerId", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC)
                .on("_id", Sort.Direction.DESC).named("ix_follow_following_page")));
        MongoIndexStartup.ensure("ix_follow_followers_page", () -> mongo.indexOps(FollowDocument.class).createIndex(new Index()
                .on("followingId", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC)
                .on("_id", Sort.Direction.DESC).named("ix_follow_followers_page")));
    }

    @Override
    public boolean createIfAbsent(Follow follow) {
        try {
            var result = mongo.upsert(byPair(follow.followerId(), follow.followingId()),
                    new Update().setOnInsert("createdAt", follow.createdAt()), FollowDocument.class);
            return result.getUpsertedId() != null;
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public boolean delete(UUID followerId, UUID followingId) {
        try {
            return mongo.remove(byPair(followerId, followingId), FollowDocument.class).getDeletedCount() > 0;
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public FollowSlice find(UUID accountId, FollowDirection direction, int limit, String cursor) {
        Criteria criteria = Criteria.where(ownerField(direction)).is(accountId.toString());
        if (cursor != null) {
            criteria = new Criteria().andOperator(criteria, afterCursor(cursor));
        }
        Query query = Query.query(criteria).with(Sort.by(Sort.Direction.DESC, "createdAt", "_id"))
                .limit(limit + 1);
        try {
            var documents = mongo.find(query, FollowDocument.class);
            boolean hasNext = documents.size() > limit;
            var page = documents.subList(0, Math.min(limit, documents.size()));
            String nextCursor = hasNext ? encodeCursor(page.get(page.size() - 1)) : null;
            return new FollowSlice(page.stream().map(FollowDocument::toFollow).toList(), nextCursor);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public long count(UUID accountId, FollowDirection direction) {
        try {
            return mongo.count(Query.query(Criteria.where(ownerField(direction)).is(accountId.toString())),
                    FollowDocument.class);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public void deleteAll(UUID accountId) {
        String id = Objects.requireNonNull(accountId, "accountId").toString();
        try {
            mongo.remove(Query.query(new Criteria().orOperator(
                    Criteria.where("followerId").is(id), Criteria.where("followingId").is(id))), FollowDocument.class);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    private static String ownerField(FollowDirection direction) {
        return switch (direction) {
            case FOLLOWERS -> "followingId";
            case FOLLOWING -> "followerId";
        };
    }

    private static Criteria afterCursor(String cursor) {
        try {
            if (cursor.length() > 128) {
                throw new IllegalArgumentException("Cursor too long");
            }
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII);
            String[] parts = decoded.split(":", -1);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Invalid cursor");
            }
            Instant createdAt = Instant.ofEpochMilli(Long.parseLong(parts[0]));
            ObjectId id = new ObjectId(parts[1]);
            return new Criteria().orOperator(Criteria.where("createdAt").lt(createdAt),
                    Criteria.where("createdAt").is(createdAt).and("_id").lt(id));
        } catch (IllegalArgumentException exception) {
            throw new FollowException(FollowException.Reason.INVALID_CURSOR, exception);
        }
    }

    private static String encodeCursor(FollowDocument document) {
        String value = document.createdAt().toEpochMilli() + ":" + document.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.US_ASCII));
    }

    private static Query byPair(UUID followerId, UUID followingId) {
        Objects.requireNonNull(followerId, "followerId");
        Objects.requireNonNull(followingId, "followingId");
        return Query.query(Criteria.where("followerId").is(followerId.toString())
                .and("followingId").is(followingId.toString()));
    }

    private static FollowException unavailable(DataAccessException cause) {
        return new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE, cause);
    }
}
