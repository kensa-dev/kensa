package dev.kensa.output;

public class JavaInheritedTests {

    public interface TestsFromAnInterface {
        default void inheritedFromInterface() {
        }
    }

    public abstract static class TestsFromABase {
        public void inheritedFromBase() {
        }
    }

    public static class InterfaceTests implements TestsFromAnInterface {
        public void declaredHere() {
        }
    }

    public static class BaseTests extends TestsFromABase {
        public void declaredHere() {
        }
    }
}
