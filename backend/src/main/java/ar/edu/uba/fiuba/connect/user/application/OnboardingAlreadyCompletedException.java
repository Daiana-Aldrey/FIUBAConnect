package ar.edu.uba.fiuba.connect.user.application;

public class OnboardingAlreadyCompletedException extends RuntimeException {

    public OnboardingAlreadyCompletedException() {
        super("El onboarding ya fue completado");
    }
}
