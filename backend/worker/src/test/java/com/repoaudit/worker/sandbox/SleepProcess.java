package com.repoaudit.worker.sandbox;

public final class SleepProcess {
    private SleepProcess() {}

    public static void main(String[] args) throws InterruptedException {
        Thread.sleep(10_000);
    }
}
