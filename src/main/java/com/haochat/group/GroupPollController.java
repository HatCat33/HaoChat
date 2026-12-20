package com.haochat.group;

import com.haochat.identity.AuthContext;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A distinct create version prevents older nodes from ignoring a requested privacy rule. */
@RestController
@RequestMapping("/api/v2/groups/{groupId}/polls")
public class GroupPollController {
    private final GroupService groups;

    public GroupPollController(GroupService groups) {
        this.groups = groups;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    GroupService.GroupPoll create(@PathVariable UUID groupId,
            @Valid @RequestBody GroupController.CreatePollRequest body, HttpServletRequest request) {
        return groups.createPoll(AuthContext.require(request), groupId, body.title(), body.description(),
                body.pollType(), body.maxChoices(), body.anonymous(), body.closesAt(), body.options(),
                body.resultVisibility(), (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE));
    }
}
