package com.clicklease.leasedemoapp.lease.web;

import java.util.List;

/** Error body: {@code { "errors": [ { "field", "message" } ] }}. Never carries rejected values. */
public record ErrorsResponse(List<FieldMessage> errors) {

    /** @param field the body field or header name; null when the error is not about one field */
    public record FieldMessage(String field, String message) {
    }

    static ErrorsResponse of(String field, String message) {
        return new ErrorsResponse(List.of(new FieldMessage(field, message)));
    }
}
