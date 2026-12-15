package com.angellight.leagueanalytics.http;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Objects;

import com.sun.net.httpserver.HttpServer;

import com.angellight.leagueanalytics.model.DataDragonDataset;
import com.angellight.leagueanalytics.model.MatchDataset;

/** Hosts the read-only object explorer on the local loopback interface. */
public final class ObjectExplorerServer implements AutoCloseable {
    private final MatchDataset dataset;
    private final DataDragonDataset dataDragonDataset;
    private final int requestedPort;
    private HttpServer server;
    private boolean started;
    private boolean closed;
    private Thread shutdownHook;

    /** Binds an explorer to localhost; port zero asks the operating system for an available port. */
    public ObjectExplorerServer(MatchDataset dataset, int port) {
        this(dataset, new DataDragonDataset(), port);
    }

    /** Binds both canonical datasets to localhost; port zero asks the OS for an available port. */
    public ObjectExplorerServer(MatchDataset dataset, DataDragonDataset dataDragonDataset, int port) {
        this.dataset = Objects.requireNonNull(dataset, "dataset");
        this.dataDragonDataset = Objects.requireNonNull(dataDragonDataset, "dataDragonDataset");
        if (port < 0 || port > 65_535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535.");
        }
        requestedPort = port;
    }

    /** Starts the server and arranges for HTTP connections to stop during JVM shutdown. */
    public synchronized void start() throws IOException {
        if (closed) {
            throw new IllegalStateException("The explorer server is already closed.");
        }
        if (started) {
            throw new IllegalStateException("The explorer server is already started.");
        }
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        server = HttpServer.create(new InetSocketAddress(loopback, requestedPort), 0);
        server.createContext("/", new ExplorerHttpHandler(dataset, dataDragonDataset));
        server.start();
        started = true;
        shutdownHook = new Thread(this::close, "league-analytics-http-shutdown");
        try {
            Runtime.getRuntime().addShutdownHook(shutdownHook);
        } catch (IllegalStateException exception) {
            close();
            throw exception;
        }
    }

    /** Returns the port selected by the operating system when this server was bound. */
    public int port() {
        if (server == null) {
            throw new IllegalStateException("The explorer server has not started.");
        }
        return server.getAddress().getPort();
    }

    /** Returns the local HTTP base URI. */
    public URI baseUri() {
        return URI.create("http://127.0.0.1:" + port());
    }

    /** Stops the local server and removes its shutdown hook when the JVM is still running. */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (started && server != null) {
            server.stop(0);
        }
        if (shutdownHook != null && Thread.currentThread() != shutdownHook) {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
                // JVM shutdown is already in progress; the hook is performing this close.
            }
        }
    }
}
