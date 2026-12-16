package com.phat.common.autoconfigure;

import org.junit.jupiter.api.Test;
import com.phat.common.autoconfigure.configuration.CommonAopAutoConfiguration;
import com.phat.common.autoconfigure.configuration.CommonWebAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import static org.junit.jupiter.api.Assertions.*;

class AutoConfigurationImportsTest {
    @Test
    void bootDiscoversCommonAopConfiguration() {
        var imports = ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader());
        assertTrue(imports.getCandidates().contains(CommonAopAutoConfiguration.class.getName()));
        assertTrue(imports.getCandidates().contains(CommonWebAutoConfiguration.class.getName()));
    }
}
