package com.smartir.remote.di

import android.content.Context
import androidx.room.Room
import com.smartir.remote.data.db.AppDatabase
import com.smartir.remote.data.db.HistoryDao
import com.smartir.remote.data.db.MIGRATION_1_2
import com.smartir.remote.data.db.MIGRATION_2_3
import com.smartir.remote.data.db.MacroDao
import com.smartir.remote.data.db.ProfileDao
import com.smartir.remote.data.db.RemoteDao
import com.smartir.remote.data.db.TimerDao
import com.smartir.remote.ir.AndroidIrTransmitter
import com.smartir.remote.ir.IrTransmitter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun db(@ApplicationContext ctx: Context): AppDatabase =
        Room.databaseBuilder(ctx, AppDatabase::class.java, "smart_ir.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()

    @Provides fun profileDao(db: AppDatabase): ProfileDao = db.profiles()
    @Provides fun remoteDao(db: AppDatabase): RemoteDao = db.remotes()
    @Provides fun historyDao(db: AppDatabase): HistoryDao = db.history()
    @Provides fun macroDao(db: AppDatabase): MacroDao = db.macros()
    @Provides fun timerDao(db: AppDatabase): TimerDao = db.timers()

    @Provides @Singleton
    fun transmitter(impl: AndroidIrTransmitter): IrTransmitter = impl
}
