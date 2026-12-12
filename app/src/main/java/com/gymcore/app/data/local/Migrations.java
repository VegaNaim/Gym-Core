package com.gymcore.app.data.local;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

public final class Migrations {
    private Migrations() {
    }

    public static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE routines ADD COLUMN uuid TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE routines ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE routines ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE routines ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0");

            database.execSQL("ALTER TABLE sessions ADD COLUMN uuid TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE sessions ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE sessions ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE sessions ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0");

            database.execSQL("ALTER TABLE set_logs ADD COLUMN uuid TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE set_logs ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE set_logs ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE set_logs ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0");
        }
    };
}
