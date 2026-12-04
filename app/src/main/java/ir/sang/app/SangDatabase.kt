package ir.sang.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SangDatabase(context: Context) : SQLiteOpenHelper(context, "sang.db", null, 5) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE blocks(
            id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT UNIQUE NOT NULL, stoneType TEXT,
            quarry TEXT, supplier TEXT, purchaseDate TEXT, weight REAL DEFAULT 0,
            length REAL DEFAULT 0, width REAL DEFAULT 0, height REAL DEFAULT 0,
            purchaseCost INTEGER DEFAULT 0, transportCost INTEGER DEFAULT 0,
            status TEXT DEFAULT 'خریداری‌شده', notes TEXT)""")
        db.execSQL("""CREATE TABLE stages(
            id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, sortOrder INTEGER DEFAULT 0,
            active INTEGER DEFAULT 1, defaultRate INTEGER DEFAULT 0, unit TEXT DEFAULT 'مبلغ ثابت')""")
        db.execSQL("""CREATE TABLE expenses(
            id INTEGER PRIMARY KEY AUTOINCREMENT, blockId INTEGER, title TEXT NOT NULL,
            category TEXT, amount INTEGER NOT NULL DEFAULT 0, quantity REAL DEFAULT 1,
            unit TEXT, expenseDate TEXT, isOverhead INTEGER DEFAULT 0, allocation TEXT,
            notes TEXT, FOREIGN KEY(blockId) REFERENCES blocks(id))""")
        db.execSQL("""CREATE TABLE slabs(
            id INTEGER PRIMARY KEY AUTOINCREMENT, blockId INTEGER NOT NULL, slabCode TEXT,
            lengthCm REAL DEFAULT 0, widthCm REAL DEFAULT 0, thicknessMm REAL DEFAULT 0,
            area REAL DEFAULT 0, quantity INTEGER NOT NULL DEFAULT 1, availableQuantity INTEGER NOT NULL DEFAULT 1, grade TEXT DEFAULT 'درجه یک', status TEXT DEFAULT 'موجود',
            notes TEXT, FOREIGN KEY(blockId) REFERENCES blocks(id))""")
        db.execSQL("""CREATE TABLE sales(
            id INTEGER PRIMARY KEY AUTOINCREMENT, slabId INTEGER, blockId INTEGER,
            saleDate TEXT, area REAL DEFAULT 0, unitPrice INTEGER DEFAULT 0,
            total INTEGER DEFAULT 0, quantity INTEGER NOT NULL DEFAULT 0, customer TEXT, notes TEXT)""")
        db.execSQL("""CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT)""")
        val defaults = listOf(
            "برش کوپ" to "مبلغ ثابت", "رزین و توری" to "مترمربع",
            "ساب و پولیش" to "مترمربع", "کالیبراسیون" to "مترمربع",
            "بسته‌بندی" to "تعداد", "حمل داخلی" to "مبلغ ثابت"
        )
        defaults.forEachIndexed { index, item ->
            val values = ContentValues().apply {
                put("name", item.first); put("unit", item.second); put("sortOrder", index)
            }
            db.insert("stages", null, values)
        }
        db.execSQL("INSERT INTO settings(key,value) VALUES('currency','ریال')")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE slabs ADD COLUMN quantity INTEGER NOT NULL DEFAULT 1")
        if (oldVersion < 3) db.execSQL("ALTER TABLE slabs ADD COLUMN availableQuantity INTEGER NOT NULL DEFAULT 1")
        if (oldVersion < 4) {
            // Existing dimensions were stored in centimeters and thickness in millimeters.
            // Convert them once to meters. Existing slab area is already m² and must not change.
            db.execSQL("UPDATE blocks SET length=length/100.0, width=width/100.0, height=height/100.0")
            db.execSQL("UPDATE slabs SET lengthCm=lengthCm/100.0, widthCm=widthCm/100.0, thicknessMm=thicknessMm/1000.0")
        }
        if (oldVersion < 5) db.execSQL("ALTER TABLE sales ADD COLUMN quantity INTEGER NOT NULL DEFAULT 0")
    }

    fun insert(table: String, values: ContentValues): Long = writableDatabase.insert(table, null, values)
    fun rows(sql: String, args: Array<String> = emptyArray(), action: (android.database.Cursor) -> Unit) {
        readableDatabase.rawQuery(sql, args).use { c -> while (c.moveToNext()) action(c) }
    }
    fun scalar(sql: String, args: Array<String> = emptyArray()): Long {
        readableDatabase.rawQuery(sql, args).use { c -> return if (c.moveToFirst()) c.getLong(0) else 0L }
    }
    fun decimalScalar(sql: String, args: Array<String> = emptyArray()): Double {
        readableDatabase.rawQuery(sql, args).use { c -> return if (c.moveToFirst()) c.getDouble(0) else 0.0 }
    }
    fun update(table: String, values: ContentValues, where: String, args: Array<String>): Int =
        writableDatabase.update(table, values, where, args)
}
