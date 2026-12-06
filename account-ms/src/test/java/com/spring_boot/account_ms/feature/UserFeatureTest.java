package com.spring_boot.account_ms.feature;

import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserFeatureTest extends FeatureTestBase {

    private static final String SORT_PARAM = "sort";

    @Test
    void me_validToken_returnsTokenOwner() throws Exception {
        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, login(SeedData.AYSEL_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(SeedData.AYSEL_ID))
                .andExpect(jsonPath("$.email").value(SeedData.AYSEL_EMAIL))
                .andExpect(jsonPath("$.role").value(Role.USER.name()));
    }

    @Test
    void me_serviceToken_returnsForbidden() throws Exception {
        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, serviceToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));
    }

    @Test
    void getAll_asUser_returnsForbidden() throws Exception {
        mockMvc.perform(get(USERS_URL).header(HttpHeaders.AUTHORIZATION, login(SeedData.AYSEL_EMAIL)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));
    }

    @Test
    void headAll_asUser_returnsForbidden() throws Exception {
        mockMvc.perform(head(USERS_URL).header(HttpHeaders.AUTHORIZATION, login(SeedData.AYSEL_EMAIL)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getAll_asAdmin_returnsPagedUsersSortedById() throws Exception {
        mockMvc.perform(get(USERS_URL).header(HttpHeaders.AUTHORIZATION, login(SeedData.ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(SeedData.ADMIN_ID))
                .andExpect(jsonPath("$.content[0].password").doesNotExist())
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(greaterThanOrEqualTo(5)));
    }

    @Test
    void getAll_sizeAboveMax_isReducedToMax() throws Exception {
        mockMvc.perform(get(USERS_URL).param("size", "500")
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));
    }

    @Test
    void getAll_sortByEmailDesc_returnsOk() throws Exception {
        mockMvc.perform(get(USERS_URL).param(SORT_PARAM, "email,desc")
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").isString());
    }

    @Test
    void getAll_sortByForbiddenField_returnsValidationErrorOnSort() throws Exception {
        mockMvc.perform(get(USERS_URL).param(SORT_PARAM, "password")
                        .header(HttpHeaders.AUTHORIZATION, login(SeedData.ADMIN_EMAIL)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors.sort").exists())
                .andExpect(jsonPath("$.errors.pageable").doesNotExist());
    }
}
