package com.brightsist.messenger.repositories;

import com.brightsist.messenger.models.Attachment;
import com.brightsist.messenger.models.enums.AttachmentStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface AttachmentRepository extends MongoRepository<Attachment, String> {

    List<Attachment> findTop200ByStatusAndCreatedAtBefore(AttachmentStatus status, LocalDateTime before);
}
