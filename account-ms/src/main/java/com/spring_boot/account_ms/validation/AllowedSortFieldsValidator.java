package com.spring_boot.account_ms.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;

public class AllowedSortFieldsValidator implements ConstraintValidator<AllowedSortFields, Pageable> {

    private List<String> allowedFields;

    @Override
    public void initialize(AllowedSortFields annotation) {
        allowedFields = List.of(annotation.value());
    }

    @Override
    public boolean isValid(Pageable pageable, ConstraintValidatorContext context) {

        if (pageable == null) {
            return true;
        }

        for (Sort.Order order : pageable.getSort()) {
            if (!allowedFields.contains(order.getProperty())) {
                reject(context);
                return false;
            }
        }

        return true;
    }

    private void reject(ConstraintValidatorContext context) {
        HibernateConstraintValidatorContext hibernateContext = context.unwrap(HibernateConstraintValidatorContext.class);
        hibernateContext.addMessageParameter("fields", String.join(", ", allowedFields));

        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("sort")
                .addConstraintViolation();
    }
}
