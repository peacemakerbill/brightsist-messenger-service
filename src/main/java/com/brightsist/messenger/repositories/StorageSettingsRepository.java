package com.brightsist.messenger.repositories;

import com.brightsist.messenger.models.StorageSettings;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface StorageSettingsRepository extends MongoRepository<StorageSettings, String> {
}
