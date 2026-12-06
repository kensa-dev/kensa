package dev.kensa.example

class KotlinWithUnparseableStatements {

    fun forLoop() {
        for (i in 1..3) {
            println(i)
        }
    }

    fun whileLoop() {
        while (false) {
            println(1)
        }
    }
}
