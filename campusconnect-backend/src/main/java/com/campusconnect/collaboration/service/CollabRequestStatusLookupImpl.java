package com.campusconnect.collaboration.service;

import com.campusconnect.collaboration.domain.RequestStatus;
import com.campusconnect.collaboration.repository.CollaborationRequestRepository;
import com.campusconnect.collaboration.repository.RequestStatusRow;
import com.campusconnect.social.api.CollabRequestStatusLookup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/** Collaboration's implementation of social's SPI. Joins the feed's read transaction. */
@Service
class CollabRequestStatusLookupImpl implements CollabRequestStatusLookup {

    private final CollaborationRequestRepository requests;

    CollabRequestStatusLookupImpl(CollaborationRequestRepository requests) {
        this.requests = requests;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> statusesForViewer(long viewerId, Collection<Long> postIds) {
        Map<Long, String> out = new HashMap<>();
        for (RequestStatusRow r : requests.findStatusRows(viewerId, postIds)) {   // ordered by id ASC
            RequestStatus s = r.status();
            out.put(r.postId(), s.name());                                        // a later row overwrites: latest wins
        }
        return out;
    }
}