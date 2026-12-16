package com.phat.common.controller;

import com.phat.common.response.ApiResponse;
import com.phat.common.response.PageResponse;
import com.phat.common.service.BaseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Only a concrete consumer controller annotated with @RestController exposes routes.
 * Errors are mapped by {@link GlobalExceptionHandler}, so every endpoint returns the same error body.
 */
public abstract class BaseController<ID, Create, Update, View> {
    private final BaseService<?, ID, Create, Update, View> service;

    protected BaseController(BaseService<?, ID, Create, Update, View> service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResponse<View>> list(@RequestParam(name = "page", defaultValue = "0") int page,
                                                 @RequestParam(name = "size", defaultValue = "20") int size) {
        return ApiResponse.success(service.list(page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<View> get(@PathVariable("id") ID id) {
        return ApiResponse.success(service.get(id));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<View>> create(@Valid @RequestBody Create request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(service.create(request)));
    }

    @PutMapping("/{id}")
    public ApiResponse<View> update(@PathVariable("id") ID id, @Valid @RequestBody Update request) {
        return ApiResponse.success(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") ID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
