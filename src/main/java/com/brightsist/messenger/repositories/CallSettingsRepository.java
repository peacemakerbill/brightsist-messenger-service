package com.brightsist.messenger.repositories;

import com.brightsist.messenger.models.CallSettings;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface CallSettingsRepository extends MongoRepository<CallSettings, String> {
}
