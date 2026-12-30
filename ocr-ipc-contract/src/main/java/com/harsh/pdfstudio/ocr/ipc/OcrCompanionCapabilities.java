package com.harsh.pdfstudio.ocr.ipc;

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;

/**
 * Capability and protocol compatibility snapshot returned by the PaddleOCR companion service.
 */
public final class OcrCompanionCapabilities implements Parcelable {

    public static final Creator<OcrCompanionCapabilities> CREATOR = new Creator<OcrCompanionCapabilities>() {
        @Override
        public OcrCompanionCapabilities createFromParcel(Parcel in) {
            return new OcrCompanionCapabilities(in);
        }

        @Override
        public OcrCompanionCapabilities[] newArray(int size) {
            return new OcrCompanionCapabilities[size];
        }
    };

    private final int protocolVersion;
    private final int minSupportedClientProtocol;
    private final long companionVersionCode;
    @NonNull
    private final String companionVersionName;
    private final boolean ocrEngineReady;
    @NonNull
    private final String[] supportedAbis;
    @NonNull
    private final String[] supportedLanguages;

    public OcrCompanionCapabilities(
            int protocolVersion,
            int minSupportedClientProtocol,
            long companionVersionCode,
            @Nullable String companionVersionName,
            boolean ocrEngineReady,
            @Nullable String[] supportedAbis,
            @Nullable String[] supportedLanguages) {
        this.protocolVersion = protocolVersion;
        this.minSupportedClientProtocol = minSupportedClientProtocol;
        this.companionVersionCode = companionVersionCode;
        this.companionVersionName = companionVersionName != null ? companionVersionName : "";
        this.ocrEngineReady = ocrEngineReady;
        this.supportedAbis = supportedAbis != null ? supportedAbis.clone() : new String[0];
        this.supportedLanguages = supportedLanguages != null ? supportedLanguages.clone() : new String[0];
    }

    private OcrCompanionCapabilities(Parcel in) {
        this.protocolVersion = in.readInt();
        this.minSupportedClientProtocol = in.readInt();
        this.companionVersionCode = in.readLong();
        String ver = in.readString();
        this.companionVersionName = ver != null ? ver : "";
        this.ocrEngineReady = in.readByte() != 0;
        String[] abis = in.createStringArray();
        this.supportedAbis = abis != null ? abis : new String[0];
        String[] langs = in.createStringArray();
        this.supportedLanguages = langs != null ? langs : new String[0];
    }

    public int getProtocolVersion() {
        return protocolVersion;
    }

    public int getMinSupportedClientProtocol() {
        return minSupportedClientProtocol;
    }

    public long getCompanionVersionCode() {
        return companionVersionCode;
    }

    @NonNull
    public String getCompanionVersionName() {
        return companionVersionName;
    }

    public boolean isOcrEngineReady() {
        return ocrEngineReady;
    }

    @NonNull
    public String[] getSupportedAbis() {
        return supportedAbis.clone();
    }

    @NonNull
    public String[] getSupportedLanguages() {
        return supportedLanguages.clone();
    }

    public boolean isCompatibleWithClient(int clientProtocolVersion) {
        return clientProtocolVersion >= minSupportedClientProtocol
                && protocolVersion >= OcrIpcConstants.MIN_SUPPORTED_PROTOCOL_VERSION;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeInt(protocolVersion);
        dest.writeInt(minSupportedClientProtocol);
        dest.writeLong(companionVersionCode);
        dest.writeString(companionVersionName);
        dest.writeByte((byte) (ocrEngineReady ? 1 : 0));
        dest.writeStringArray(supportedAbis);
        dest.writeStringArray(supportedLanguages);
    }

    @NonNull
    @Override
    public String toString() {
        return "OcrCompanionCapabilities{" +
                "protocolVersion=" + protocolVersion +
                ", minSupportedClientProtocol=" + minSupportedClientProtocol +
                ", companionVersionCode=" + companionVersionCode +
                ", companionVersionName='" + companionVersionName + '\'' +
                ", ocrEngineReady=" + ocrEngineReady +
                ", supportedAbis=" + Arrays.toString(supportedAbis) +
                '}';
    }
}
