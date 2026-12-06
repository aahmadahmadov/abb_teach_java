package com.spring_boot.account_ms.validation;

import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder.NodeBuilderCustomizableContext;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.hibernate.validator.constraintvalidation.HibernateConstraintViolationBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AllowedSortFieldsValidatorTest {

    private static final String TEMPLATE = "{validation.sort.allowed}";

    private final AllowedSortFieldsValidator validator = new AllowedSortFieldsValidator();
    private final HibernateConstraintValidatorContext context = mock(HibernateConstraintValidatorContext.class);
    private final HibernateConstraintViolationBuilder builder = mock(HibernateConstraintViolationBuilder.class);
    private final NodeBuilderCustomizableContext node = mock(NodeBuilderCustomizableContext.class);

    @BeforeEach
    void setUp() {
        AllowedSortFields annotation = mock(AllowedSortFields.class);
        when(annotation.value()).thenReturn(new String[]{"id", "email"});
        validator.initialize(annotation);

        when(context.unwrap(HibernateConstraintValidatorContext.class)).thenReturn(context);
        when(context.getDefaultConstraintMessageTemplate()).thenReturn(TEMPLATE);
        when(context.buildConstraintViolationWithTemplate(TEMPLATE)).thenReturn(builder);
        when(builder.addPropertyNode(anyString())).thenReturn(node);
    }

    @Test
    void isValid_null_returnsTrue() {
        assertThat(validator.isValid(null, context)).isTrue();
    }

    @Test
    void isValid_unsorted_returnsTrue() {
        assertThat(validator.isValid(PageRequest.of(0, 20), context)).isTrue();
        verifyNoInteractions(builder);
    }

    @Test
    void isValid_allowedFields_returnsTrue() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by("email").and(Sort.by("id")));

        assertThat(validator.isValid(pageable, context)).isTrue();
    }

    @Test
    void isValid_allowedFieldDesc_returnsTrue() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "email"));

        assertThat(validator.isValid(pageable, context)).isTrue();
    }

    @Test
    void isValid_oneBadAmongGood_returnsFalseOnSortWithAllowedList() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by("id").and(Sort.by("password")).and(Sort.by("email")));

        boolean result = validator.isValid(pageable, context);

        assertThat(result).isFalse();
        verify(context).addMessageParameter("fields", "id, email");
        verify(context).disableDefaultConstraintViolation();
        verify(builder).addPropertyNode("sort");
        verify(node).addConstraintViolation();
    }
}
