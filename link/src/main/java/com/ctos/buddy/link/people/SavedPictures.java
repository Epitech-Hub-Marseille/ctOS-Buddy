package com.ctos.buddy.link.people;

import java.util.List;

/** The pictures saved under one label. The database lists them oldest first. */
final class SavedPictures {
    private SavedPictures() {
    }

    static int count(FaceDatabase faces, String label) throws FaceException {
        int count = 0;
        for (String saved : faces.labels()) {
            if (saved.equals(label)) {
                count++;
            }
        }
        return count;
    }

    /** Drops what an earlier enrolment saved, once a new one succeeded. */
    static void removeOldest(FaceDatabase faces, String label, int howMany) throws FaceException {
        remove(faces, label, 0, howMany);
    }

    /** Drops what a failed enrolment saved, keeping the pictures that were there before. */
    static void removeNewest(FaceDatabase faces, String label, int keep) throws FaceException {
        remove(faces, label, keep, Integer.MAX_VALUE);
    }

    /** Removes the pictures numbered from first (included) to end (excluded) among those of the label. */
    private static void remove(FaceDatabase faces, String label, int first, int end) throws FaceException {
        List<String> labels = faces.labels();
        int number = count(faces, label);
        // From the end of the database, so a removal does not move the pictures still to be checked.
        for (int index = labels.size() - 1; index >= 0; index--) {
            if (!labels.get(index).equals(label)) {
                continue;
            }
            number--;
            if (number >= first && number < end) {
                faces.forget(index, label);
            }
        }
    }
}
