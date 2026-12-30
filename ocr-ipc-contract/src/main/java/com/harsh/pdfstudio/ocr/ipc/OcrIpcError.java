package com.harsh.pdfstudio.ocr.ipc;

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Version-stable IPC error payload with explicit integer error codes.
 */
public final class OcrIpcError implements Parcelable {

    public static final int ERROR_NONE = 0;
    public static final int ERROR_UNAUTHORIZED = 1001;
    public static final int ERROR_INCOMPATIBLE_PROTOCOL = 1002;
    public static final int ERROR_MODEL_NOT_READY = 1003;
    public static final int ERROR_INVALID_INPUT = 1004;
    public static final int ERROR_CANCELLED = 1005;
    public static final int ERROR_INTERNAL = 1006;
    public static final int ERROR_SERVICE_DISCONNECTED = 1007;
    public static final int ERROR_TIMEOUT = 1008;
    public static final int ERROR_NOT_IMPLEMENTED = 1009;

    public static final Creator<OcrIpcError> CREATOR = new Creator<OcrIpcError>() {
        @Override
        public OcrIpcError createFromParcel(Parcel in) {
            return new OcrIpcError(in);
        }

        @Override
        public OcrIpcError[] newArray(int size) {
            return new OcrIpcError[size];
        }
    };

    private final int code;
    @NonNull
    private final String message;
    private final boolean recoverable;

    public OcrIpcError(int code, @Nullable String message, boolean recoverable) {
        this.code = code;
        this.message = message != null ? message : "";
        this.recoverable = recoverable;
    }

    private OcrIpcError(Parcel in) {
        this.code = in.readInt();
        String msg = in.readString();
        this.message = msg != null ? msg : "";
        this.recoverable = in.readByte() != 0;
    }

    public int getCode() {
        return code;
    }

    @NonNull
    public String getMessage() {
        return message;
    }

    public boolean isRecoverable() {
        return recoverable;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeInt(code);
        dest.writeString(message);
        dest.writeByte((byte) (recoverable ? 1 : 0));
    }
}
