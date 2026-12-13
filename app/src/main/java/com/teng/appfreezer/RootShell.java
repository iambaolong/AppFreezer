package com.teng.appfreezer;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 常驻的 root shell 会话：只启动一次 su，后续命令复用同一个进程，
 * 冻结/解冻几乎是立即返回，避免每次操作都重新弹授权、等新进程。
 */
public class RootShell implements Closeable {

    private static final String MARK = "__ROOT_CMD_DONE__";
    private static final String EOF = "__ROOT_EOF__";

    private Process process;
    private Writer stdin;
    private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();

    public static class Result {
        public final boolean ok;
        public final String output;

        public Result(boolean ok, String output) {
            this.ok = ok;
            this.output = output == null ? "" : output;
        }
    }

    private synchronized boolean ensureOpen() {
        if (process != null && process.isAlive()) {
            return true;
        }
        close();
        try {
            ProcessBuilder builder = new ProcessBuilder("su");
            builder.redirectErrorStream(true);
            process = builder.start();
            stdin = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
            final Process current = process;
            lines.clear();
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(current.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            lines.offer(line);
                        }
                    } catch (IOException ignored) {
                        // 进程结束，下面统一补 EOF 标记
                    }
                    lines.offer(EOF);
                }
            }, "root-shell-reader");
            reader.setDaemon(true);
            reader.start();
            return true;
        } catch (IOException e) {
            process = null;
            stdin = null;
            return false;
        }
    }

    /**
     * 执行一条命令并读取输出。
     *
     * @param timeoutMs 首次授权时用户可能要点授权弹窗，建议给足时间。
     */
    public synchronized Result exec(String command, long timeoutMs) {
        if (!ensureOpen()) {
            return new Result(false, "无法启动 su，请确认设备已 Root 并已授权");
        }
        try {
            stdin.write(command + "\n");
            stdin.write("echo " + MARK + "$?\n");
            stdin.flush();
        } catch (IOException e) {
            close();
            return new Result(false, "写入 su 会话失败：" + e.getMessage());
        }

        StringBuilder output = new StringBuilder();
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            long remain = deadline - System.currentTimeMillis();
            if (remain <= 0) {
                return new Result(false, "执行超时：" + command);
            }
            String line;
            try {
                line = lines.poll(remain, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new Result(false, "操作已中断");
            }
            if (line == null) {
                return new Result(false, "执行超时：" + command);
            }
            if (EOF.equals(line)) {
                close();
                return new Result(false, "su 会话已断开，请重试");
            }
            if (line.startsWith(MARK)) {
                String code = line.substring(MARK.length()).trim();
                return new Result("0".equals(code), output.toString().trim());
            }
            output.append(line).append('\n');
        }
    }

    @Override
    public synchronized void close() {
        try {
            if (stdin != null) {
                stdin.close();
            }
        } catch (IOException ignored) {
        }
        stdin = null;
        if (process != null) {
            process.destroy();
            process = null;
        }
    }
}
