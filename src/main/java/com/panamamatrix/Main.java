package com.panamamatrix;

public class Main {
    public static void main(String[] args) {
        int rows = 100_000_000;

        OptionTable table = new OptionTable(rows);
        table.fillRandom(42);

        System.out.println("Rows: " + table.rows());
        System.out.println("Off-heap bytes: " + table.byteSize());
        for (int i = 0; i < 3; i++) {
            System.out.printf("Row %d: spot=%.2f strike=%.2f time=%.2f vol=%.2f rate=%.2f%n", i,
                    table.get(OptionTable.SPOT, i), table.get(OptionTable.STRIKE, i),
                    table.get(OptionTable.TIME, i), table.get(OptionTable.VOL, i),
                    table.get(OptionTable.RATE, i));
        }

        table.close();

        try {
            table.get(OptionTable.SPOT, 0);
        } catch (IllegalStateException e) {
            System.out.println("After close: " + e.getMessage());
        }
    }
}