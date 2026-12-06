package com.kjh.member.follow.adapter.out.mongo;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import java.util.Objects;
import java.util.UUID;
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
        mongo.indexOps(FollowDocument.class).createIndex(new Index()
                .on("followerId", Sort.Direction.ASC).on("followingId", Sort.Direction.ASC)
                .unique().named("uk_follow_pair"));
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
