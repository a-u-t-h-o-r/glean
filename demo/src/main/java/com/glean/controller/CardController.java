package com.glean.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.CardAddSedimentsRequest;
import com.glean.domain.dto.CardAddSedimentsResponse;
import com.glean.domain.dto.CardCreateRequest;
import com.glean.domain.dto.CardCreateResponse;
import com.glean.domain.dto.CardDetailResponse;
import com.glean.domain.dto.CardPatchRequest;
import com.glean.domain.dto.CardSuggestRequest;
import com.glean.domain.dto.CardSuggestResponse;
import com.glean.domain.dto.CardSummary;
import com.glean.domain.dto.PagedResult;
import com.glean.service.CardService;

/** 卡片（api-spec §5.6）。删卡不删沉淀。 */
@RestController
@RequestMapping("/api/cards")
public class CardController {

    private final CardService cardService;

    public CardController(CardService cardService) {
        this.cardService = cardService;
    }

    @GetMapping
    public PagedResult<CardSummary> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) Long knowledgePointId) {
        return cardService.list(CurrentUser.id(), page, size, knowledgePointId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CardCreateResponse create(@RequestBody CardCreateRequest request) {
        return cardService.create(CurrentUser.id(), request);
    }

    @GetMapping("/{cardId}")
    public CardDetailResponse detail(@PathVariable Long cardId) {
        return cardService.detail(CurrentUser.id(), cardId);
    }

    @PatchMapping("/{cardId}")
    public CardDetailResponse patch(@PathVariable Long cardId, @RequestBody CardPatchRequest request) {
        return cardService.patch(CurrentUser.id(), cardId, request);
    }

    @DeleteMapping("/{cardId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long cardId) {
        cardService.delete(CurrentUser.id(), cardId);
    }

    @PostMapping("/{cardId}/sediments")
    public CardAddSedimentsResponse addSediments(@PathVariable Long cardId,
            @RequestBody CardAddSedimentsRequest request) {
        return cardService.addSediments(CurrentUser.id(), cardId, request);
    }

    @DeleteMapping("/{cardId}/sediments/{sedimentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeSediment(@PathVariable Long cardId, @PathVariable Long sedimentId) {
        cardService.removeSediment(CurrentUser.id(), cardId, sedimentId);
    }

    @PostMapping("/suggest")
    public CardSuggestResponse suggest(@RequestBody CardSuggestRequest request) {
        return cardService.suggest(CurrentUser.id(), request);
    }
}