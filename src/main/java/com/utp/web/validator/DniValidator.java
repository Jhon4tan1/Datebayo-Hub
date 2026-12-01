package com.utp.web.validator;

import com.utp.web.util.Faces;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import jakarta.faces.validator.FacesValidator;
import jakarta.faces.validator.Validator;
import jakarta.faces.validator.ValidatorException;

import java.util.regex.Pattern;

/** Validador JSF: el DNI es opcional, pero si se escribe debe tener exactamente 8 dígitos. */
@FacesValidator("dniValidator")
public class DniValidator implements Validator<String> {

    private static final Pattern DNI = Pattern.compile("\\d{8}");

    @Override
    public void validate(FacesContext context, UIComponent component, String value) throws ValidatorException {
        if (value == null || value.isBlank()) return;
        if (!DNI.matcher(value.trim()).matches()) {
            throw new ValidatorException(
                    new FacesMessage(FacesMessage.SEVERITY_ERROR, Faces.msg("validation.dni"), null));
        }
    }
}
