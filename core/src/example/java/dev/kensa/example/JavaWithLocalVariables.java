package dev.kensa.example;

import dev.kensa.Action;
import dev.kensa.ActionContext;
import dev.kensa.GivensContext;
import dev.kensa.StateCollector;

import java.util.function.Function;

public class JavaWithLocalVariables {

    private String name;
    private String greeting;

    public void withoutALocalVariableEveryStepIsRendered() {
        given(aNameOf("Kensa"));
        whenever(theGreetingIsBuilt());
        then(theGreeting(), "Hello, Kensa");
    }

    public void aLocalVariableInTheMiddle() {
        given(aNameOf("Kensa"));
        String expected = "Hello, Kensa";
        whenever(theGreetingIsBuilt());
        then(theGreeting(), expected);
    }

    public void primitiveLocalAtTheStart() {
        int x = 5;
        whenever(theGreetingIsBuilt());
    }

    public void varLocalAtTheStart() {
        var x = 5;
        whenever(theGreetingIsBuilt());
    }

    public void finalLocalAtTheStart() {
        final int x = 5;
        whenever(theGreetingIsBuilt());
    }

    public void lambdaLocalAtTheStart() {
        Function<Integer, Integer> increment = i -> i + 1;
        whenever(theGreetingIsBuilt());
    }

    public void methodReferenceLocalInTheMiddle() {
        given(aNameOf("Kensa"));
        Function<Integer, String> render = String::valueOf;
        whenever(theGreetingIsBuilt());
    }

    public void localInsideALambdaBlock() {
        given(() -> {
            int x = 5;
            thing(x);
        });
        whenever(theGreetingIsBuilt());
    }

    public void localInsideALambdaLocalBlock() {
        Runnable r = () -> {
            int x = 5;
            thing(x);
        };
        whenever(theGreetingIsBuilt());
    }

    private void thing(int x) {
    }

    private void given(Runnable block) {
    }

    private void given(Action<GivensContext> action) {
    }

    private void whenever(Action<ActionContext> action) {
    }

    private void then(StateCollector<String> collector, String expected) {
    }

    private Action<GivensContext> aNameOf(String value) {
        return context -> name = value;
    }

    private Action<ActionContext> theGreetingIsBuilt() {
        return context -> greeting = "Hello, " + name;
    }

    private StateCollector<String> theGreeting() {
        return context -> greeting;
    }
}
