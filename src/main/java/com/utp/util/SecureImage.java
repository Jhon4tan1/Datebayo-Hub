package com.utp.util;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

/** Validación por decodificación real; no confía en extensión ni Content-Type del navegador. */
public final class SecureImage {
    public static final int MAX_BYTES=5*1024*1024;
    private static final long MAX_PIXELS=25_000_000L;
    public record Verified(String mimeType,String extension) { }
    private SecureImage() { }
    public static Verified verify(byte[] bytes) throws IOException {
        if(bytes==null||bytes.length==0||bytes.length>MAX_BYTES)throw new IOException("Tamaño de imagen inválido");
        try(ImageInputStream input=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
            if(input==null)throw new IOException("Imagen no reconocida");
            Iterator<ImageReader> readers=ImageIO.getImageReaders(input);
            if(!readers.hasNext())throw new IOException("El archivo no contiene una imagen decodificable");
            ImageReader reader=readers.next();
            try{
                reader.setInput(input,true,true);
                String format=reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                String mime,extension;
                if(format.equals("png")){mime="image/png";extension=".png";}
                else if(format.equals("jpeg")||format.equals("jpg")){mime="image/jpeg";extension=".jpg";}
                else throw new IOException("Solo se admiten imágenes JPEG o PNG");
                int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<1||height<1||width>10000||height>10000||(long)width*height>MAX_PIXELS)throw new IOException("Dimensiones de imagen no permitidas");
                if(reader.read(0)==null)throw new IOException("Imagen incompleta");
                return new Verified(mime,extension);
            }catch(RuntimeException e){throw new IOException("Imagen inválida",e);}
            finally{reader.dispose();}
        }
    }
}