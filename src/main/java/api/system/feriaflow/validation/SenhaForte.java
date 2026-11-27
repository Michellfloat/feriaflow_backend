package api.system.feriaflow.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

@Documented
@Constraint(validatedBy = SenhaForteValidator.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface SenhaForte {

    String message() default "A senha deve ter entre 8 e 72 bytes, conter letra maiÃºscula, minÃºscula, nÃºmero e sÃ­mbolo, sem espaÃ§os.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}