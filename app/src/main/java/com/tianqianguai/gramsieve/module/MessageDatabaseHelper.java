package com.tianqianguai.gramsieve.module;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public final class MessageDatabaseHelper extends SQLiteOpenHelper implements MessageStore {
    private static final String DATABASE_NAME = "gramsieve_messages.db";
    private static final int DATABASE_VERSION = 6;
    private static final String TABLE_NAME = "cached_messages";
    private static final String EDIT_HISTORY_TABLE_NAME = "edit_history";

    public MessageDatabaseHelper(Context context) { super(context, DATABASE_NAME, null, DATABASE_VERSION); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_NAME + " (dialog_id INTEGER, message_id INTEGER, sender_id INTEGER, text TEXT, caption TEXT, timestamp INTEGER, media_type TEXT, media_id TEXT, cached_media_path TEXT, is_recalled INTEGER DEFAULT 0, is_edited INTEGER DEFAULT 0, edited_text TEXT, PRIMARY KEY (dialog_id, message_id))");
        db.execSQL("CREATE INDEX idx_recalled ON " + TABLE_NAME + " (dialog_id, is_recalled)");
        db.execSQL("CREATE INDEX idx_edited ON " + TABLE_NAME + " (dialog_id, is_edited)"); createEditHistoryTable(db);
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) { db.execSQL("CREATE INDEX IF NOT EXISTS idx_recalled ON " + TABLE_NAME + " (dialog_id, is_recalled)"); db.execSQL("CREATE INDEX IF NOT EXISTS idx_edited ON " + TABLE_NAME + " (dialog_id, is_edited)"); }
        if (oldVersion < 3) { ContentValues values = new ContentValues(); values.put("is_edited", 0); values.put("is_recalled", 0); values.putNull("edited_text"); db.update(TABLE_NAME, values, "is_edited = 1 OR is_recalled = 1", null); }
        if (oldVersion < 4) { db.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN media_type TEXT"); db.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN media_id TEXT"); }
        if (oldVersion < 5) db.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN cached_media_path TEXT");
        if (oldVersion < 6) { createEditHistoryTable(db); migrateExistingEditedRows(db); }
    }
    public void insertMessage(MessageCache.CachedMessage message) { SQLiteDatabase db=getWritableDatabase(); ContentValues values=values(message); db.insertWithOnConflict(TABLE_NAME,null,values,SQLiteDatabase.CONFLICT_REPLACE); }
    public void insertOrReplaceFresh(MessageCache.CachedMessage message) { SQLiteDatabase db=getWritableDatabase(); ContentValues values=values(message); values.put("is_recalled",0); values.put("is_edited",0); values.putNull("edited_text"); db.insertWithOnConflict(TABLE_NAME,null,values,SQLiteDatabase.CONFLICT_REPLACE); }
    public void insertEditHistory(MessageCache.CachedMessage message) { getWritableDatabase().insert(EDIT_HISTORY_TABLE_NAME,null,messageValues(message)); }
    public void updateMessage(MessageCache.CachedMessage message) { ContentValues v=new ContentValues(); v.put("is_recalled",message.isRecalled?1:0); v.put("is_edited",message.isEdited?1:0); v.put("edited_text",message.editedText); getWritableDatabase().update(TABLE_NAME,v,"dialog_id = ? AND message_id = ?",new String[]{String.valueOf(message.dialogId),String.valueOf(message.messageId)}); }
    public void deleteMessage(long dialogId,long messageId) { String[] a={String.valueOf(dialogId),String.valueOf(messageId)}; SQLiteDatabase db=getWritableDatabase(); db.delete(TABLE_NAME,"dialog_id = ? AND message_id = ?",a); db.delete(EDIT_HISTORY_TABLE_NAME,"dialog_id = ? AND message_id = ?",a); }
    @Override public void deleteDialog(long dialogId) { String[] a={String.valueOf(dialogId)}; SQLiteDatabase db=getWritableDatabase(); db.delete(TABLE_NAME,"dialog_id = ?",a); db.delete(EDIT_HISTORY_TABLE_NAME,"dialog_id = ?",a); }
    public MessageCache.CachedMessage getMessage(long dialogId,long messageId) { Cursor c=getReadableDatabase().query(TABLE_NAME,null,"dialog_id = ? AND message_id = ?",new String[]{String.valueOf(dialogId),String.valueOf(messageId)},null,null,null); if(c==null)return null; try{return c.moveToFirst()?cursorToMessage(c):null;}finally{c.close();} }
    public List<MessageCache.CachedMessage> getRecalledMessages(long dialogId) { List<MessageCache.CachedMessage> m=new ArrayList<>(); Cursor c=getReadableDatabase().query(TABLE_NAME,null,"dialog_id = ? AND is_recalled = 1",new String[]{String.valueOf(dialogId)},null,null,"message_id ASC"); if(c==null)return m; try{while(c.moveToNext())m.add(cursorToMessage(c));}finally{c.close();} return m; }
    public List<MessageCache.CachedMessage> getEditedMessages(long dialogId) { return queryHistory("dialog_id = ?",new String[]{String.valueOf(dialogId)},"timestamp DESC, _id DESC"); }
    public List<MessageCache.CachedMessage> getEditHistory(long dialogId,long messageId) { return queryHistory("dialog_id = ? AND message_id = ?",new String[]{String.valueOf(dialogId),String.valueOf(messageId)},"timestamp DESC, _id DESC"); }
    private List<MessageCache.CachedMessage> queryHistory(String selection,String[] args,String order) { List<MessageCache.CachedMessage> m=new ArrayList<>(); Cursor c=getReadableDatabase().query(EDIT_HISTORY_TABLE_NAME,null,selection,args,null,null,order); if(c==null)return m; try{while(c.moveToNext())m.add(cursorToMessage(c));}finally{c.close();} return m; }
    private void createEditHistoryTable(SQLiteDatabase db) { db.execSQL("CREATE TABLE IF NOT EXISTS " + EDIT_HISTORY_TABLE_NAME + " (_id INTEGER PRIMARY KEY AUTOINCREMENT, dialog_id INTEGER, message_id INTEGER, sender_id INTEGER, text TEXT, caption TEXT, timestamp INTEGER, media_type TEXT, media_id TEXT, cached_media_path TEXT, is_recalled INTEGER DEFAULT 0, is_edited INTEGER DEFAULT 1, edited_text TEXT)"); db.execSQL("CREATE INDEX IF NOT EXISTS idx_edit_history_message ON " + EDIT_HISTORY_TABLE_NAME + " (dialog_id, message_id, timestamp)"); db.execSQL("CREATE INDEX IF NOT EXISTS idx_edit_history_dialog ON " + EDIT_HISTORY_TABLE_NAME + " (dialog_id, timestamp)"); }
    private void migrateExistingEditedRows(SQLiteDatabase db) { db.execSQL("INSERT INTO " + EDIT_HISTORY_TABLE_NAME + " (dialog_id, message_id, sender_id, text, caption, timestamp, media_type, media_id, cached_media_path, is_recalled, is_edited, edited_text) SELECT dialog_id, message_id, sender_id, text, caption, timestamp, media_type, media_id, cached_media_path, is_recalled, is_edited, edited_text FROM " + TABLE_NAME + " WHERE is_edited = 1"); }
    private ContentValues values(MessageCache.CachedMessage m) { ContentValues v=new ContentValues(); v.put("dialog_id",m.dialogId); v.put("message_id",m.messageId); v.put("sender_id",m.senderId); v.put("text",m.text); v.put("caption",m.caption); v.put("timestamp",m.timestamp); v.put("media_type",m.mediaType); v.put("media_id",m.mediaId); v.put("cached_media_path",m.cachedMediaPath); v.put("is_recalled",m.isRecalled?1:0); v.put("is_edited",m.isEdited?1:0); v.put("edited_text",m.editedText); return v; }
    private ContentValues messageValues(MessageCache.CachedMessage m) { return values(m); }
    private MessageCache.CachedMessage cursorToMessage(Cursor c) { int mt=c.getColumnIndex("media_type"), mi=c.getColumnIndex("media_id"), cp=c.getColumnIndex("cached_media_path"); return new MessageCache.CachedMessage(c.getLong(c.getColumnIndexOrThrow("dialog_id")),c.getLong(c.getColumnIndexOrThrow("message_id")),c.getLong(c.getColumnIndexOrThrow("sender_id")),c.getString(c.getColumnIndexOrThrow("text")),c.getString(c.getColumnIndexOrThrow("caption")),c.getLong(c.getColumnIndexOrThrow("timestamp")),mt>=0?c.getString(mt):null,mi>=0?c.getString(mi):null,cp>=0?c.getString(cp):null,c.getInt(c.getColumnIndexOrThrow("is_recalled"))!=0,c.getInt(c.getColumnIndexOrThrow("is_edited"))!=0,c.getString(c.getColumnIndexOrThrow("edited_text"))); }
}
