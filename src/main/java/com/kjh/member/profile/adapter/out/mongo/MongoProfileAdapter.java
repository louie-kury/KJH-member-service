package com.kjh.member.profile.adapter.out.mongo;

import com.kjh.member.common.MongoIndexStartup;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class MongoProfileAdapter implements ProfileStorePort, InitializingBean {

    private static final String HANDLE_INDEX = "uk_profile_handle";

    private final MongoTemplate mongo;

    public MongoProfileAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void afterPropertiesSet() {
        MongoIndexStartup.ensure(mongo.indexOps(ProfileDocument.class),
                new Index().on("nicknameKey", Sort.Direction.ASC).unique().named("uk_profile_nickname"));
        // Sparse: profiles created before handles and withdrawal tombstones have no handleKey.
        MongoIndexStartup.ensure(mongo.indexOps(ProfileDocument.class),
                new Index().on("handleKey", Sort.Direction.ASC).unique().sparse().named(HANDLE_INDEX));
    }

    @Override
    public boolean createIfAbsent(UUID accountId, Handle handle, Nickname nickname) {
        // An existing or withdrawn UUID matches the upsert and changes nothing, so retries never hit the unique indexes.
        Update insertOnly = new Update().setOnInsert("handle", handle.value())
                .setOnInsert("handleKey", handle.key())
                .setOnInsert("nickname", nickname.value())
                .setOnInsert("nicknameKey", nickname.key());
        try {
            return mongo.upsert(byId(accountId), insertOnly, ProfileDocument.class).getUpsertedId() != null;
        } catch (DuplicateKeyException exception) {
            boolean handleTaken = String.valueOf(exception.getMessage()).contains(HANDLE_INDEX);
            throw new ProfileException(handleTaken ? ProfileException.Reason.HANDLE_ALREADY_EXISTS
                    : ProfileException.Reason.NICKNAME_ALREADY_EXISTS, exception);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<Profile> find(UUID accountId) {
        try {
            return Optional.ofNullable(mongo.findOne(activeById(accountId), ProfileDocument.class))
                    .map(ProfileDocument::toProfile);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<Profile> findByHandle(Handle handle) {
        try {
            Query query = Query.query(Criteria.where("handleKey").is(handle.key()).and("withdrawnAt").exists(false));
            return Optional.ofNullable(mongo.findOne(query, ProfileDocument.class)).map(ProfileDocument::toProfile);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<MemberStatus> findStatus(UUID accountId) {
        Query query = byId(accountId);
        query.fields().include("withdrawnAt");
        try {
            return Optional.ofNullable(mongo.findOne(query, ProfileDocument.class))
                    .map(document -> document.withdrawnAt() == null ? MemberStatus.ACTIVE : MemberStatus.WITHDRAWN);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public List<Profile> findAll(Collection<UUID> accountIds) {
        if (accountIds.isEmpty()) {
            return List.of();
        }
        try {
            var ids = accountIds.stream().map(UUID::toString).toList();
            return mongo.find(Query.query(Criteria.where("_id").in(ids).and("withdrawnAt").exists(false)),
                            ProfileDocument.class)
                    .stream().map(ProfileDocument::toProfile).toList();
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<Profile> update(UUID accountId, ProfileChanges changes, ProfileMedia profileMedia) {
        Update update = new Update();
        if (changes.nickname() != null) {
            update.set("nickname", changes.nickname().value()).set("nicknameKey", changes.nickname().key());
        }
        if (changes.statusMessagePresent()) {
            update.set("statusMessage", changes.statusMessage());
        }
        if (changes.profileMediaPresent()) {
            update.set("profileMedia", ProfileDocument.Media.from(profileMedia));
        }
        try {
            return Optional.ofNullable(mongo.findAndModify(activeById(accountId), update,
                    FindAndModifyOptions.options().returnNew(true), ProfileDocument.class))
                    .map(ProfileDocument::toProfile);
        } catch (DuplicateKeyException exception) {
            throw new ProfileException(ProfileException.Reason.NICKNAME_ALREADY_EXISTS, exception);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public boolean nicknameExists(Nickname nickname) {
        try {
            return mongo.exists(Query.query(Criteria.where("nicknameKey").is(nickname.key())), ProfileDocument.class);
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public boolean withdraw(UUID accountId, Instant withdrawnAt) {
        // Nicknames cannot contain ':', so this key releases the nickname and stays unique per UUID.
        Update update = new Update().min("withdrawnAt", withdrawnAt)
                .set("nicknameKey", "withdrawn:" + accountId)
                .unset("nickname").unset("statusMessage").unset("profileMedia")
                // Auth frees the loginId on withdrawal, so the handle must be free for a new account.
                .unset("handle").unset("handleKey")
                // Profiles saved before #49 may still hold the removed profileImageUrl field.
                .unset("profileImageUrl");
        try {
            boolean alreadyWithdrawn = mongo.exists(
                    Query.query(Criteria.where("_id").is(accountId.toString()).and("withdrawnAt").exists(true)),
                    ProfileDocument.class);
            mongo.upsert(byId(accountId), update, ProfileDocument.class);
            return !alreadyWithdrawn;
        } catch (DataAccessException exception) {
            throw unavailable(exception);
        }
    }

    private static Query activeById(UUID accountId) {
        return Query.query(Criteria.where("_id").is(accountId.toString()).and("withdrawnAt").exists(false));
    }

    private static Query byId(UUID accountId) {
        return Query.query(Criteria.where("_id").is(accountId.toString()));
    }

    private static ProfileException unavailable(DataAccessException cause) {
        return new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE, cause);
    }
}
