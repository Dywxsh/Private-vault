package com.example.privatevault.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.security.crypto.MasterKey
import com.google.crypto.tink.Aead
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.AeadKeyTemplates
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** The database and its journal see only opaque slots and ciphertext. The slot
 * binds the record to its parent and entry. Media keys are never copied here. */
internal class NameCodec(private val aead: Aead) {
    private fun context(slot: String) = "astra/names/v1/$slot".toByteArray()

    fun encode(slot: String, record: NameRecord): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeByte(1)
            it.writeBoolean(record.directory)
            it.writeUTF(record.name)
            it.writeUTF(record.mediaAad)
        }
        return aead.encrypt(bytes.toByteArray(), context(slot))
    }

    fun decode(slot: String, data: ByteArray): NameRecord =
        DataInputStream(aead.decrypt(data, context(slot)).inputStream()).use {
            check(it.readUnsignedByte() == 1)
            val folder = it.readBoolean()
            NameRecord(it.readUTF(), it.readUTF(), folder).also { _ -> check(it.read() == -1) }
        }
}

internal class NameIndex private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx, "vault-names-v1.db", null, 1), NameStore {
    private val codec: NameCodec

    init {
        AeadConfig.register()
        val preferences = "vault_names_key_v1"
        val builder = AndroidKeysetManager.Builder()
            .withSharedPref(ctx, "keyset", preferences)
            .withMasterKeyUri("android-keystore://" + MasterKey.DEFAULT_MASTER_KEY_ALIAS)
        // Do not generate a replacement key for a populated store.
        if (!ctx.getSharedPreferences(preferences, Context.MODE_PRIVATE).contains("keyset")) {
            check(!ctx.getDatabasePath("vault-names-v1.db").exists())
            builder.withKeyTemplate(AeadKeyTemplates.AES256_GCM)
        }
        val manager = builder.build()
        check(manager.isUsingKeystore)
        codec = NameCodec(manager.keysetHandle.getPrimitive(Aead::class.java))
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE names (slot TEXT PRIMARY KEY NOT NULL, payload BLOB NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        error("Unsupported name index version")

    override fun load(): Map<String, NameRecord> {
        val entries = mutableMapOf<String, NameRecord>()
        readableDatabase.rawQuery("SELECT slot,payload FROM names", null).use { rows ->
            while (rows.moveToNext()) {
                val slot = rows.getString(0)
                entries[slot] = codec.decode(slot, rows.getBlob(1))
            }
        }
        return entries
    }

    override fun write(records: Map<String, NameRecord>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.compileStatement("INSERT OR REPLACE INTO names VALUES (?,?)").use { put ->
                for ((slot, record) in records) {
                    put.bindString(1, slot)
                    put.bindBlob(2, codec.encode(slot, record))
                    put.executeInsert()
                    db.rawQuery("SELECT payload FROM names WHERE slot=?", arrayOf(slot)).use {
                        check(it.moveToFirst() && codec.decode(slot, it.getBlob(0)) == record)
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun remove(slots: Collection<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (slot in slots) db.delete("names", "slot=?", arrayOf(slot))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        private var tree: VaultTree? = null

        @Synchronized fun open(ctx: Context, root: File, trashName: (String) -> String?): VaultTree {
            tree?.let { return it }
            val index = NameIndex(ctx.applicationContext)
            return try {
                VaultTree(root, index).apply { prepare(trashName) }.also { tree = it }
            } catch (e: Exception) {
                index.close()
                throw e
            }
        }
    }
}
