package com.evrental.rider;

import com.evrental.scan.AadhaarNumber;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The Aadhaar's own check digit must be right. A mistyped digit passes a
 * "12 digits" pattern but not this, so it is refused at onboarding while the
 * rider is still at the counter.
 *
 * <p>It only judges a value that is exactly 12 ASCII digits. Blank is left to
 * {@code @NotBlank} and a wrong shape to {@code @Pattern}, so a bad value yields
 * one violation on the field, not two competing messages.
 */
@Documented
@Constraint(validatedBy = AadhaarChecksum.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface AadhaarChecksum {

    String message() default "This Aadhaar number isn't valid — check the digits";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Validator for {@link AadhaarChecksum}. */
    class Validator implements ConstraintValidator<AadhaarChecksum, String> {
        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || value.length() != 12 || !value.chars().allMatch(ch -> ch >= '0' && ch <= '9')) {
                return true;
            }
            return AadhaarNumber.isValid(value);
        }
    }
}
