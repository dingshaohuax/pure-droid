package dev.local.preloads;

import android.content.IntentSender;

// Dhizuku invokes transactions FIRST_CALL_TRANSACTION + 1 and + 2.
interface IOwner {
    void onCreate() = 1;
    void onDestroy() = 2;
    String change(String pkg, long version, boolean restore, in IntentSender result) = 10;
    String inspect() = 11;
}
