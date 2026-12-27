package com.brightsist.messenger.repositories;

import com.brightsist.messenger.models.UserPresence;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface UserPresenceRepository extends MongoRepository<UserPresence, String> {
}