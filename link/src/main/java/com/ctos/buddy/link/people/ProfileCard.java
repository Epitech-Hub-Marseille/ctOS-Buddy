package com.ctos.buddy.link.people;

import java.util.List;

/** What the server lets the robot show about a person besides name and role (people.card). */
public final class ProfileCard {
    /** Null when the profile has no job title. */
    public final String title;
    public final List<String> departments;
    public final List<Clearance> clearances;
    /** Base64 JPEG, null when the profile has none. */
    public final String photo;

    /** One level a person is cleared to, drawn like its badge in the console. */
    public static final class Clearance {
        public final String code;
        public final String name;
        /** "#rrggbb", chosen in the console. */
        public final String color;
        /** Null when it counts on every site. */
        public final String site;

        public Clearance(String code, String name, String color, String site) {
            this.code = code;
            this.name = name;
            this.color = color;
            this.site = site;
        }
    }

    public ProfileCard(String title, List<String> departments, List<Clearance> clearances, String photo) {
        this.title = title;
        this.departments = departments;
        this.clearances = clearances;
        this.photo = photo;
    }
}
