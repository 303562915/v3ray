package com.v2ray.ang;

/**
 * Runs commands with the identity Shizuku was started with (shell, or root when Shizuku runs as
 * root). The transaction code for [destroy] is fixed by the Shizuku user-service protocol.
 */
interface IUserService {
    void destroy() = 16777114;
    String exec(in String[] cmd) = 1;
}
