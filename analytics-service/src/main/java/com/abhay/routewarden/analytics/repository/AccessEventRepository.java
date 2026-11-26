package com.abhay.routewarden.analytics.repository;

import com.abhay.routewarden.analytics.document.AccessEventDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AccessEventRepository extends MongoRepository<AccessEventDocument, String> {
}
