package com.sandrox.tattempo.bridge;

/** A single result, delivered on the Android main thread. */
public interface Reply {
    void complete(String json);
}
