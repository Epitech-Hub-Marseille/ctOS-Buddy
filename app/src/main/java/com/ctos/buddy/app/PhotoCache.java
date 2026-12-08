package com.ctos.buddy.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.util.Log;

/** Keeps the last decoded photo: a card is redrawn many times a second. */
final class PhotoCache {
    private static final String TAG = "ctos.card";

    private String decodedText;
    private Bitmap decodedPhoto;

    /** @return null when there is no photo or it cannot be read */
    Bitmap decode(String base64Jpeg) {
        if (base64Jpeg == null) {
            return null;
        }
        if (base64Jpeg.equals(decodedText)) {
            return decodedPhoto;
        }
        decodedText = base64Jpeg;
        try {
            byte[] jpeg = Base64.decode(base64Jpeg, Base64.DEFAULT);
            decodedPhoto = cropToSquare(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length));
        } catch (IllegalArgumentException damaged) {
            Log.w(TAG, "a saved photo cannot be read, the card shows none: " + damaged.getMessage());
            decodedPhoto = null;
        }
        return decodedPhoto;
    }

    /** Cards have square frames. The sides are cut off rather than squeezing the face into one. */
    private static Bitmap cropToSquare(Bitmap photo) {
        if (photo == null) {
            return null;
        }
        int side = Math.min(photo.getWidth(), photo.getHeight());
        return Bitmap.createBitmap(photo, (photo.getWidth() - side) / 2, (photo.getHeight() - side) / 2, side, side);
    }
}
