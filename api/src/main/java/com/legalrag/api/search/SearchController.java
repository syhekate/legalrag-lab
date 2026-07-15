package com.legalrag.api.search;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class SearchController {

	private final SearchService searchService;

	public SearchController(SearchService searchService) {
		this.searchService = searchService;
	}

	@PostMapping("/api/search")
	@ResponseStatus(HttpStatus.OK)
	public SearchResponse search(@RequestBody SearchRequest request) {
		if (request == null || request.query() == null || request.query().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "query는 비어 있을 수 없습니다");
		}
		return searchService.search(request.query(), request.topK());
	}
}
