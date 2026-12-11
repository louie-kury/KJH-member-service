package com.kjh.member.follow.adapter.out.mongo;

import com.kjh.member.common.MongoIndexStartup;
import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.domain.model.FollowSlice;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class MongoFollowAdapter implements FollowStorePort, InitializingBean {

    static final Duration PENDING_TTL = Duration.ofMinutes(10);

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
        MongoIndexStartup.ensure("ttl_follow_pending", () -> mongo.indexOps(FollowDocument.class).createIndex(new Index()
                .on("pendingUntil", Sort.Direction.ASC).expire(0).named("ttl_follow_pending")));
    }

    @Override
    public boolean createPending(Follow follow, UUID token) {
        Query pending = pending(follow.followerId(), follow.followingId());
        Update claim = new Update().set("createdAt", follow.createdAt())
                .set("pendingUntil", follow.createdAt().plus(PENDING_TTL))
                .set("pendingToken", Objects.requireNonNull(token, "token").toString());
        try {
            try {
                mongo.upsert(pending, claim, FollowDocument.class);
                return true;
            } catch (DuplicateKeyException exception) {
                // The pair is confirmed, or a concurrent request inserted it as pending first.
                return mongo.updateFirst(pending, claim, FollowDocument.class).getMatchedCount() > 0;
            }
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public boolean confirm(UUID followerId, UUID followingId, UUID token) {
        try {
            return mongo.updateFirst(ownedPending(followerId, followingId, token),
                    new Update().unset("pendingUntil").unset("pendingToken"), FollowDocument.class)
                    .getModifiedCount() > 0;
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public void deletePending(UUID followerId, UUID followingId, UUID token) {
        try {
            mongo.remove(ownedPending(followerId, followingId, token), FollowDocument.class);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public boolean delete(UUID followerId, UUID followingId) {
        try {
            FollowDocument removed = mongo.findAndRemove(byPair(followerId, followingId), FollowDocument.class);
            return removed != null && removed.pendingUntil() == null;
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public FollowSlice find(UUID accountId, FollowDirection direction, int limit, String cursor) {
        Criteria criteria = confirmed(ownerField(direction), accountId);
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
            return mongo.count(Query.query(confirmed(ownerField(direction), accountId)), FollowDocument.class);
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

    private static Criteria confirmed(String ownerField, UUID accountId) {
        return Criteria.where(ownerField).is(accountId.toString()).and("pendingUntil").exists(false);
    }

    private static Query pending(UUID followerId, UUID followingId) {
        return byPair(followerId, followingId).addCriteria(Criteria.where("pendingUntil").exists(true));
    }

    private static Query ownedPending(UUID followerId, UUID followingId, UUID token) {
        return pending(followerId, followingId).addCriteria(
                Criteria.where("pendingToken").is(Objects.requireNonNull(token, "token").toString()));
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
