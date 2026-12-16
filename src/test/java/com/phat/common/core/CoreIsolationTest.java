package com.phat.common.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoreIsolationTest {
    @Test
    void coreWorksWithoutInfrastructure() throws ReflectiveOperationException, java.io.IOException {
        var classes = com.phat.common.core.error.ErrorCode.class.getProtectionDomain().getCodeSource().getLocation();
        try (var loader = new java.net.URLClassLoader(new java.net.URL[]{classes}, ClassLoader.getPlatformClassLoader())) {
            var type = loader.loadClass("com.phat.common.core.error.ErrorCode");
            var code = loader.loadClass("com.phat.common.core.error.CommonErrorCode").getField("NOT_FOUND").get(null);
            var error = loader.loadClass("com.phat.common.core.exception.BusinessException")
                    .getConstructor(type).newInstance(code);
            assertEquals("Resource not found", ((RuntimeException) error).getMessage());
        }
    }
}
