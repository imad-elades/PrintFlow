package com.printflow.customer.web;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class PublicRegistrationTest {
    @Test void acceptsStrongPassword() { assertNull(PublicRegistrationController.passwordProblem("Atelier-Textile-2026!", "sara@example.ma")); }
    @Test void rejectsShort() { assertNotNull(PublicRegistrationController.passwordProblem("Ab1!", "a@b.ma")); }
    @Test void rejectsMissingClasses() {
        assertNotNull(PublicRegistrationController.passwordProblem("alllowercase123!", "a@b.ma"));
        assertNotNull(PublicRegistrationController.passwordProblem("ALLUPPERCASE123!", "a@b.ma"));
        assertNotNull(PublicRegistrationController.passwordProblem("NoDigitsHere!!!!", "a@b.ma"));
        assertNotNull(PublicRegistrationController.passwordProblem("NoSpecial12345Abc", "a@b.ma"));
    }
    @Test void rejectsEmailInside() { assertNotNull(PublicRegistrationController.passwordProblem("Sara.martin-2026!X", "sara.martin@example.ma")); }
}
