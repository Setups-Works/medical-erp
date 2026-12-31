package com.setupsworks.marunthagam.modules.accounting.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.accounting.domain.PostingEvent;
import com.setupsworks.marunthagam.modules.accounting.domain.PostingRole;
import com.setupsworks.marunthagam.modules.accounting.domain.PostingRule;
import com.setupsworks.marunthagam.modules.accounting.domain.SystemLedger;
import com.setupsworks.marunthagam.modules.accounting.domain.SystemPostingRule;
import com.setupsworks.marunthagam.modules.accounting.dto.response.PostingRulesResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface PostingRuleMapper {

    PostingRulesResponse.Ledger toLedger(SystemLedger ledger);

    @Mapping(target = "event", source = "event.code")
    @Mapping(target = "label", source = "event.label")
    @Mapping(target = "note", source = "event.note")
    PostingRulesResponse.Event toEvent(PostingEvent event, List<PostingRulesResponse.Role> roles);

    PostingRulesResponse.Role toRole(PostingRole role, PostingRulesResponse.Step current,
            List<PostingRulesResponse.Step> upcoming, List<PostingRulesResponse.Step> history);

    @Mapping(target = "own", constant = "true")
    PostingRulesResponse.Step toStep(PostingRule rule, String ledgerName);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "own", constant = "false")
    PostingRulesResponse.Step toStep(SystemPostingRule rule, String ledgerName);
}
