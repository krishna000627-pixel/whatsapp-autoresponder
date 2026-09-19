package com.krishna.whatsappautoresponder.di

import android.content.Context
import androidx.room.Room
import com.krishna.whatsappautoresponder.data.repository.AppDatabase
import com.krishna.whatsappautoresponder.data.repository.ReplyLogDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "autoresponder_db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideReplyLogDao(db: AppDatabase): ReplyLogDao = db.replyLogDao()
}
