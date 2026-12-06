package dev.kensa.example;

public class JavaWithUnparseableStatements {

    public void forLoop() {
        for (int i = 0; i < 3; i++) {
            System.out.println(i);
        }
    }

    public void switchStatement() {
        int x = 1;
        switch (x) {
            case 1: break;
            default: break;
        }
    }

    public void tryCatch() {
        try {
            System.out.println(1);
        } catch (Exception e) {
            System.out.println(2);
        }
    }
}
