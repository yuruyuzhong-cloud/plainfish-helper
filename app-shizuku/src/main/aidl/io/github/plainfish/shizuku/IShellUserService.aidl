package io.github.plainfish.shizuku;

import android.os.ParcelFileDescriptor;

interface IShellUserService {
    void destroy() = 16777114;
    int getUid() = 1;
    int execTap(int x, int y) = 2;
    int execPress(int x, int y, long durationMs) = 3;
    ParcelFileDescriptor captureScreencapRaw() = 4;
    int holdDown(int x, int y) = 5;
    int holdUp(int x, int y) = 6;
    int execSwipe(int x1, int y1, int x2, int y2, long durationMs) = 7;
}
