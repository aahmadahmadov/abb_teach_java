package com.spring_boot.account_ms.feature;

import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.config.OpenApiConfig;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import java.util.Locale;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OpenApiFeatureTest extends FeatureTestBase {

    private static final String DEBIT = "$.paths['/api/accounts/by-number/{accountNumber}/debit'].post";
    private static final String REGISTER = "$.paths['/api/auth/register'].post";

    @ParameterizedTest
    @MethodSource(TestData.LOCALES)
    void apiDocs_everyLanguage_resolvesTextsAndKeepsAuthPublic(Locale locale) throws Exception {
        mockMvc.perform(get("/v3/api-docs").header(HttpHeaders.ACCEPT_LANGUAGE, locale.getLanguage()))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("\"api."))))
                .andExpect(jsonPath(DEBIT + ".summary").value(text("api.account.debit.summary", locale)))
                .andExpect(jsonPath("$.security[0]." + OpenApiConfig.BEARER_AUTH).exists())
                .andExpect(jsonPath(REGISTER + ".security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post" + ".security").isEmpty())
                .andExpect(jsonPath(DEBIT + ".security").doesNotExist())
                .andExpect(jsonPath(REGISTER + ".responses['" + HttpStatus.CREATED.value() + "']").exists())
                .andExpect(jsonPath(REGISTER + ".responses['" + HttpStatus.OK.value() + "']").doesNotExist());
    }
}
