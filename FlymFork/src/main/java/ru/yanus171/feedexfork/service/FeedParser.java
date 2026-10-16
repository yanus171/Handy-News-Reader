package ru.yanus171.feedexfork.service;

import static ru.yanus171.feedexfork.MainApplication.getContext;
import static ru.yanus171.feedexfork.service.FetcherService.CHARSET;
import static ru.yanus171.feedexfork.service.FetcherService.ENCODING;
import static ru.yanus171.feedexfork.service.FetcherService.FETCHMODE_DIRECT;
import static ru.yanus171.feedexfork.service.FetcherService.FETCHMODE_REENCODE;
import static ru.yanus171.feedexfork.service.FetcherService.Status;
import static ru.yanus171.feedexfork.utils.NetworkUtils.NATIVE;
import static ru.yanus171.feedexfork.utils.NetworkUtils.OKHTTP;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.util.Xml;

import org.jetbrains.annotations.NotNull;
import org.xml.sax.ContentHandler;
import org.xml.sax.SAXException;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Date;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.parser.RssAtomParser;
import ru.yanus171.feedexfork.provider.FeedData.FeedColumns;
import ru.yanus171.feedexfork.utils.Connection;
import ru.yanus171.feedexfork.utils.NetworkUtils;

/**
 * Разбор RSS/Atom: чтение из Connection, определение кодировки,
 * передача в {@link RssAtomParser}, извлечение favicon.
 *
 * <p>Вынесено из {@link FetcherService} (шаг 3.3 волны 3).</p>
 */
public final class FeedParser {

    private FeedParser() {
    }

    /** Публичный API: чтение потока в строку с заданной кодировкой. */
    public static String ToString(InputStream inputStream, Xml.Encoding encoding) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        byte[] byteBuffer = new byte[4096];
        int n;
        while ((n = inputStream.read(byteBuffer)) > 0) {
            Status().AddBytes(n);
            outputStream.write(byteBuffer, 0, n);
        }
        String content = outputStream.toString(encoding.name());
        content = CleanRSS(content);
        return content;
    }

    private static String ToString(Reader reader) {
        Scanner scanner = new Scanner(reader).useDelimiter("\\A");
        String content = scanner.hasNext() ? scanner.next() : "";
        Status().AddBytes(content.length());
        content = CleanRSS(content);
        return content;
    }

    @NotNull
    private static String CleanRSS(String content) {
        content = content.replace(" & ", " &amp; ");
        content = content.replaceAll("<[a-z]+?:", "<");
        content = content.replaceAll("</[a-z]+?:", "</");
        content = content.replace("&mdash;", "-");
        content = content.replace("&ndash;", "-");
        content = content.replace((char) 0x1F, ' ');
        content = content.replace((char) 0x02, ' ');
        content = content.replace((char) 0x01, ' ');
        content = content.replace(String.valueOf((char) 0x00), "");
        { // remove duplicate attrs
            Matcher matcher = Pattern.compile("xmlns:media=\"[^\"]+\"").matcher(content);
            int count = 0;
            while (matcher.find()) {
                count++;
                if (count > 1) {
                    content = matcher.replaceFirst("");
                    break;
                }
            }
            return content;
        }
    }

    static int ParseRSSAndAddEntries(String feedUrl, Cursor cursor, long keepDateBorderTime, String feedId) {
        RssAtomParser handler = null;

        int fetchModePosition = cursor.getColumnIndex(FeedColumns.FETCH_MODE);
        int realLastUpdatePosition = cursor.getColumnIndex(FeedColumns.REAL_LAST_UPDATE);
        int retrieveFullscreenPosition = cursor.getColumnIndex(FeedColumns.RETRIEVE_FULLTEXT);
        int autoImageDownloadPosition = cursor.getColumnIndex(FeedColumns.IS_IMAGE_AUTO_LOAD);
        int titlePosition = cursor.getColumnIndex(FeedColumns.NAME);

        Connection connection = null;
        ContentResolver cr = contentResolver();
        try {
            connection = new Connection(feedUrl, OKHTTP);
            String contentType = connection.getContentType();
            int fetchMode = cursor.getInt(fetchModePosition);

            boolean autoDownloadImages = cursor.isNull(autoImageDownloadPosition) || cursor.getInt(autoImageDownloadPosition) == 1;

            if (fetchMode == 0) {
                if (contentType != null) {
                    int index = contentType.indexOf(CHARSET);
                    if (index > -1) {
                        int index2 = contentType.indexOf(';', index);
                        try {
                            Xml.findEncodingByName(index2 > -1 ? contentType.substring(index + 8, index2) : contentType.substring(index + 8));
                            fetchMode = FETCHMODE_DIRECT;
                        } catch (UnsupportedEncodingException ignored) {
                            fetchMode = FETCHMODE_REENCODE;
                        }
                    } else {
                        fetchMode = FETCHMODE_REENCODE;
                    }
                } else {
                    BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                    char[] chars = new char[20];
                    int length = bufferedReader.read(chars);
                    Status().AddBytes(length);
                    String xmlDescription = new String(chars, 0, length);
                    connection.disconnect();
                    connection = new Connection(feedUrl, OKHTTP);
                    int start = xmlDescription.indexOf(ENCODING);
                    if (start > -1) {
                        try {
                            Xml.findEncodingByName(xmlDescription.substring(start + 10, xmlDescription.indexOf('"', start + 11)));
                            fetchMode = FETCHMODE_DIRECT;
                        } catch (UnsupportedEncodingException ignored) {
                            fetchMode = FETCHMODE_REENCODE;
                        }
                    } else {
                        fetchMode = FETCHMODE_DIRECT;
                    }
                }
                ContentValues values = new ContentValues();
                values.put(FeedColumns.FETCH_MODE, fetchMode);
                cr.update(FeedColumns.CONTENT_URI(feedId), values, null, null);
            }

            handler = new RssAtomParser(new Date(cursor.getLong(realLastUpdatePosition)),
                    keepDateBorderTime,
                    feedId,
                    cursor.getString(titlePosition),
                    feedUrl,
                    cursor.getInt(retrieveFullscreenPosition) == 1);
            handler.setFetchImages(NetworkUtils.needDownloadPictures() && autoDownloadImages);

            InputStream inputStream = connection.getInputStream();
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            String xmlText = ReadAll(inputStream, outputStream);

            if (xmlText.isEmpty() || connection.getCode() != HttpURLConnection.HTTP_OK) {
                connection.disconnect();
                connection = new Connection(feedUrl, NATIVE);
                inputStream = connection.getInputStream();
                outputStream = new ByteArrayOutputStream();
                xmlText = ReadAll(inputStream, outputStream);
            }

            switch (fetchMode) {
                default:
                case FETCHMODE_DIRECT: {
                    if (contentType != null) {
                        int index = contentType.indexOf(CHARSET);
                        int index2 = contentType.indexOf(';', index);
                        parseXml(inputStream,
                                Xml.findEncodingByName(index2 > -1 ? contentType.substring(index + 8, index2) : contentType.substring(index + 8)),
                                handler);
                    } else
                        Xml.parse(CleanRSS(xmlText), handler);
                    break;
                }
                case FETCHMODE_REENCODE: {
                    int start = xmlText.indexOf(ENCODING);
                    if (start > -1) {
                        parseXml(new StringReader(new String(outputStream.toByteArray(),
                                        xmlText.substring(start + 10,
                                                xmlText.indexOf('"', start + 11))).trim()),
                                handler);
                    } else {
                        if (contentType != null) {
                            int index = contentType.indexOf(CHARSET);
                            if (index > -1) {
                                int index2 = contentType.indexOf(';', index);
                                try {
                                    StringReader reader = new StringReader(new String(outputStream.toByteArray(), index2 > -1 ? contentType.substring(
                                            index + 8, index2) : contentType.substring(index + 8)));
                                    parseXml(reader, handler);
                                } catch (Exception ignored) {
                                }
                            } else {
                                StringReader reader = new StringReader(outputStream.toString());
                                parseXml(reader, handler);
                            }
                        }
                    }
                    break;
                }
            }
            retrieveFavicon(feedUrl, feedId, handler);
        } catch (FileNotFoundException e) {
            if (handler == null || (!handler.isDone() && !handler.isCancelled())) {
                ContentValues values = new ContentValues();
                values.put(FeedColumns.FETCH_MODE, 0);
                values.put(FeedColumns.ERROR, getContext().getString(R.string.error_feed_error));
                cr.update(FeedColumns.CONTENT_URI(feedId), values, null, null);
                Status().SetError(cursor.getString(titlePosition) + ": " + getContext().getString(R.string.error_feed_error), feedId, "", e);
                FetcherService.addNotUpdatedFeed(feedId, cursor.getString(titlePosition), e);
            }
        } catch (Exception e) {
            if (handler == null || (!handler.isDone() && !handler.isCancelled())) {
                ContentValues values = new ContentValues();
                values.put(FeedColumns.FETCH_MODE, 0);
                values.put(FeedColumns.ERROR, e.getMessage() != null ? e.getMessage() : getContext().getString(R.string.error_feed_process));
                cr.update(FeedColumns.CONTENT_URI(feedId), values, null, null);
                Status().SetError(cursor.getString(titlePosition) + ": " + e.toString(), feedId, "", e);
                FetcherService.addNotUpdatedFeed(feedId, cursor.getString(titlePosition), e);
            }
        } finally {
            if (connection != null)
                connection.disconnect();
        }
        return handler != null ? handler.getNewCount() : 0;
    }

    private static void retrieveFavicon(String feedUrl, String feedId, RssAtomParser handler) throws MalformedURLException {
        if (handler != null) {
            if (handler.getFeedLink() != null)
                NetworkUtils.retrieveFavicon(getContext(), new URL(handler.getFeedLink()), feedId);
            else
                NetworkUtils.retrieveFavicon(getContext(), new URL(feedUrl), feedId);
        }
    }

    @NotNull
    private static String ReadAll(InputStream inputStream, ByteArrayOutputStream outputStream) throws IOException {
        String xmlText;
        byte[] byteBuffer = new byte[4096];
        int n;
        while ((n = inputStream.read(byteBuffer)) > 0) {
            Status().AddBytes(n);
            outputStream.write(byteBuffer, 0, n);
        }
        xmlText = outputStream.toString().trim();
        return xmlText;
    }

    private static void parseXml(InputStream in, Xml.Encoding encoding, ContentHandler contentHandler) throws IOException, SAXException {
        Status().ChangeProgress(R.string.parseXml);
        Xml.parse(ToString(in, encoding).trim(), contentHandler);
        Status().ChangeProgress("");
        Status().AddBytes(contentHandler.toString().length());
    }

    private static void parseXml(Reader reader, ContentHandler contentHandler) throws IOException, SAXException {
        Status().ChangeProgress(R.string.parseXml);
        Xml.parse(ToString(reader), contentHandler);
        Status().ChangeProgress("");
        Status().AddBytes(contentHandler.toString().length());
    }

    private static ContentResolver contentResolver() {
        return getContext().getContentResolver();
    }
}
