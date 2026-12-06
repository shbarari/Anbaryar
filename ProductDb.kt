package ir.anbaryar.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ProductDb(context: Context) : SQLiteOpenHelper(context, "anbaryar.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE products(material TEXT NOT NULL, description TEXT NOT NULL, barcode TEXT NOT NULL, warehouse TEXT DEFAULT '', bin TEXT DEFAULT '', PRIMARY KEY(material, barcode, warehouse))")
        db.execSQL("CREATE INDEX idx_products_barcode ON products(barcode)")
        db.execSQL("CREATE TABLE counts(id INTEGER PRIMARY KEY AUTOINCREMENT, material TEXT NOT NULL, barcode TEXT, warehouse TEXT NOT NULL, stage INTEGER NOT NULL, quantity REAL NOT NULL, user_name TEXT, updated_at INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'saved', UNIQUE(material, warehouse, stage))")
        db.execSQL("CREATE TABLE count_history(id INTEGER PRIMARY KEY AUTOINCREMENT, material TEXT NOT NULL, warehouse TEXT NOT NULL, stage INTEGER NOT NULL, old_quantity REAL, new_quantity REAL, changed_at INTEGER NOT NULL, user_name TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun findBarcode(code: String): List<Product> {
        val out = mutableListOf<Product>()
        readableDatabase.rawQuery("SELECT material,description,barcode,warehouse,bin FROM products WHERE barcode=?", arrayOf(code)).use { c ->
            while (c.moveToNext()) out += Product(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))
        }
        return out
    }
    fun replaceProducts(rows: List<Product>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("products", null, null)
            val st = db.compileStatement("INSERT OR REPLACE INTO products(material,description,barcode,warehouse,bin) VALUES(?,?,?,?,?)")
            rows.forEach { p ->
                st.clearBindings(); st.bindString(1,p.material); st.bindString(2,p.description); st.bindString(3,p.barcode); st.bindString(4,p.warehouse); st.bindString(5,p.bin); st.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun saveCount(p: Product, stage: Int, qty: Double, user: String = "") {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var old: Double? = null
            db.rawQuery("SELECT quantity FROM counts WHERE material=? AND warehouse=? AND stage=?", arrayOf(p.material,p.warehouse,stage.toString())).use { if(it.moveToFirst()) old=it.getDouble(0) }
            val now = System.currentTimeMillis()
            db.execSQL("INSERT OR REPLACE INTO counts(material,barcode,warehouse,stage,quantity,user_name,updated_at,status) VALUES(?,?,?,?,?,?,?,'saved')", arrayOf(p.material,p.barcode,p.warehouse,stage,qty,user,now))
            db.execSQL("INSERT INTO count_history(material,warehouse,stage,old_quantity,new_quantity,changed_at,user_name) VALUES(?,?,?,?,?,?,?)", arrayOf(p.material,p.warehouse,stage,old,qty,now,user))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}

data class Product(val material: String, val description: String, val barcode: String, val warehouse: String = "", val bin: String = "")
