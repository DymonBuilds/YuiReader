package com.yui.reader;
import java.io.*;
import javax.xml.parsers.*;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import java.nio.charset.StandardCharsets;
final class SafeXml {
 static Document parse(InputStream in)throws Exception{
  if(in==null)throw new IOException("Missing EPUB metadata");
  ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
  while((n=in.read(buf))!=-1){if(out.size()+n>8*1024*1024)throw new IOException("EPUB metadata too large");out.write(buf,0,n);}
  byte[] bytes=out.toByteArray();
  // Reject declarations in ASCII-compatible and UTF-16/32 XML before parsing.
  String probe=new String(bytes,StandardCharsets.ISO_8859_1).replace("\u0000","");
  if(probe.contains("<!DOCTYPE")||probe.contains("<!ENTITY"))throw new IOException("DTD declarations are not supported in EPUB metadata");
  DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);
  for(String feature:new String[]{"http://xml.org/sax/features/external-general-entities","http://xml.org/sax/features/external-parameter-entities","http://apache.org/xml/features/nonvalidating/load-external-dtd"})try{f.setFeature(feature,false);}catch(ParserConfigurationException ignored){}
  DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((publicId,systemId)->{throw new SAXException("External XML resource blocked");});
  return b.parse(new ByteArrayInputStream(bytes));
 }
}
