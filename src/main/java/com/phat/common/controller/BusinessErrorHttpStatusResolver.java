package com.phat.common.controller;

import com.phat.common.core.exception.BusinessException;
import org.springframework.http.HttpStatusCode;

/** Maps consumer business errors to a client status. Return null to use the default 400. */
@FunctionalInterface
public interface BusinessErrorHttpStatusResolver {
    HttpStatusCode resolve(BusinessException failure);
}
