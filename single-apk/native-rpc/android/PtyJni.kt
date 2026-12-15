package com.termux.terminal

/** Package-local access to the native PTY helpers already shipped in libtermux.so. */
internal object PtyJni {
    fun createSubprocess(
        cmd: String,
        cwd: String,
        args: Array<String>,
        env: Array<String>,
        processId: IntArray,
        rows: Int,
        cols: Int,
    ): Int = JNI.createSubprocess(cmd, cwd, args, env, processId, rows, cols)

    fun setWindowSize(fd: Int, rows: Int, cols: Int) = JNI.setPtyWindowSize(fd, rows, cols)

    fun waitFor(pid: Int): Int = JNI.waitFor(pid)

    fun close(fd: Int) = JNI.close(fd)
}
