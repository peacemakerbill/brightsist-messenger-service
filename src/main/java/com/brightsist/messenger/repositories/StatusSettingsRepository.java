package com.brightsist.messenger.repositories;

import com.brightsist.messenger.models.StatusSettings;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface StatusSettingsRepository extends MongoRepository<StatusSettings, String> {
}
