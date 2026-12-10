package mod.chiselsandbits.retro.text;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import mod.chiselsandbits.retro.fine.BlockInformationIds;
import mod.chiselsandbits.retro.fine.RetroVoxel;

/**
 * Chisels &amp; Bits Retro, client: draws a text with a system font ( AWT ) and
 * turns it into chiseled blocks. The font only exists on this computer, so the
 * server receives the finished bits. Ported from the 1.12.2 Retro build.
 */
public final class TextRasterizer
{

	private TextRasterizer()
	{
	}

	/** text styles. */
	public static final int RAISED = 0, STENCIL = 1, ENGRAVE = 2;

	public static final class Params
	{
		/** RAISED, STENCIL or ENGRAVE. */
		public int mode = RAISED;

		/** extra space between letters / lines, in bits of the resolution. */
		public int letterSpacing;
		public int lineSpacing;

		public String[] lines = new String[] { "" };
		public String font = defaultFont();
		public boolean bold;
		public boolean italic;

		/** line height in blocks. */
		public double height = 1.0;

		/** 1 = 1/16, 2 = 1/32, 4 = 1/64, 8 = 1/128. */
		public int subdivision = 1;

		/** letter depth, in bits of the chosen resolution. */
		public int depth = 2;

		/** backing plate thickness in bits, 0 = none. */
		public int plate = 0;

		/** BlockInformationIds ids, 0 = not set. */
		public int material;
		public int plateMaterial;

		public Params copy()
		{
			final Params p = new Params();
			p.lines = lines.clone();
			p.font = font;
			p.bold = bold;
			p.italic = italic;
			p.height = height;
			p.subdivision = subdivision;
			p.depth = depth;
			p.plate = plate;
			p.material = material;
			p.plateMaterial = plateMaterial;
			p.mode = mode;
			p.letterSpacing = letterSpacing;
			p.lineSpacing = lineSpacing;
			return p;
		}

		public boolean sameAs(
				final Params o )
		{
			return o != null && Arrays.equals( lines, o.lines ) && font.equals( o.font ) && bold == o.bold && italic == o.italic && height == o.height && subdivision == o.subdivision && depth == o.depth && plate == o.plate && material == o.material && plateMaterial == o.plateMaterial && mode == o.mode && letterSpacing == o.letterSpacing && lineSpacing == o.lineSpacing;
		}

		public String label()
		{
			final StringBuilder sb = new StringBuilder();
			for ( final String l : lines )
			{
				if ( !l.isEmpty() )
				{
					sb.append( sb.length() > 0 ? " / " : "" ).append( l );
				}
			}
			return sb.toString();
		}
	}

	public static final class Result
	{
		public TextTemplate template;
		public byte[] data;

		/** problem key for the GUI, null when fine. */
		public String problem;
		public Object[] problemArgs = new Object[0];

		public int bits;
		public int maxFineCells;
		public int maxBlockBytes;
	}

	/**
	 * The letters of a line ( code points, so CJK extension characters stay
	 * whole ).
	 */
	private static List<String> letters(
			final String line )
	{
		final List<String> out = new ArrayList<String>();
		for ( int i = 0; i < line.length(); )
		{
			final int cp = line.codePointAt( i );
			out.add( new String( Character.toChars( cp ) ) );
			i += Character.charCount( cp );
		}
		return out;
	}

	private static String[] fonts;

	// fonts Java does not list itself, loaded from their files.
	private static final java.util.Map<String, Font> loaded = new java.util.HashMap<String, Font>();

	public static synchronized String[] fonts()
	{
		if ( fonts == null )
		{
			final java.util.TreeSet<String> names = new java.util.TreeSet<String>( String.CASE_INSENSITIVE_ORDER );
			try
			{
				names.addAll( Arrays.asList( GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames( Locale.getDefault() ) ) );
			}
			catch ( final Throwable t )
			{
				names.addAll( Arrays.asList( Font.SANS_SERIF, Font.SERIF, Font.MONOSPACED ) );
			}

			loadUserFonts( names );
			fonts = names.toArray( new String[names.size()] );
		}
		return fonts;
	}

	/**
	 * Windows 10+ can install fonts for one user only
	 * ( %LOCALAPPDATA%\Microsoft\Windows\Fonts ), Java 8 does not see those.
	 * Load them from their files ( TrueType and OpenType, also CFF ).
	 */
	private static void loadUserFonts(
			final java.util.Set<String> names )
	{
		final String local = System.getenv( "LOCALAPPDATA" );
		if ( local == null )
		{
			return;
		}

		final java.io.File[] files = new java.io.File( local, "Microsoft/Windows/Fonts" ).listFiles();
		if ( files == null )
		{
			return;
		}

		for ( final java.io.File f : files )
		{
			final String n = f.getName().toLowerCase( Locale.ROOT );
			if ( !n.endsWith( ".ttf" ) && !n.endsWith( ".otf" ) && !n.endsWith( ".ttc" ) )
			{
				continue;
			}

			try
			{
				final Font font = Font.createFont( Font.TRUETYPE_FONT, f );
				final String name = font.getFamily( Locale.getDefault() );
				if ( name != null && !names.contains( name ) && !names.contains( font.getFamily( Locale.ENGLISH ) ) )
				{
					names.add( name );
					loaded.put( name, font );
				}
			}
			catch ( final Throwable t )
			{
				// not a font Java can read.
			}
		}
	}

	/**
	 * A font by the name shown in the list.
	 */
	public static synchronized Font font(
			final String name,
			final int style,
			final float size )
	{
		fonts();
		final Font f = loaded.get( name );
		return f != null ? f.deriveFont( style, size ) : new Font( name, style, (int) size );
	}

	public static String defaultFont()
	{
		for ( final String want : new String[] { "\u5fae\u8edf\u6b63\u9ed1\u9ad4", "Microsoft JhengHei", "Microsoft JhengHei UI", "\u5fae\u8f6f\u96c5\u9ed1", "Microsoft YaHei" } )
		{
			for ( final String f : fonts() )
			{
				if ( f.equalsIgnoreCase( want ) )
				{
					return f;
				}
			}
		}
		return Font.SANS_SERIF;
	}

	/**
	 * @param maxBlocks
	 *            / maxFineCells the server's limits, checked here so the GUI
	 *            can say what is wrong before uploading.
	 */
	public static Result build(
			final Params p,
			final int maxBlocks,
			final int maxFineCells )
	{
		final Result r = new Result();
		final int s = Math.max( 1, p.subdivision );
		final int res = 16 * s;
		final int lineH = Math.max( 4, (int) Math.round( p.height * res ) );

		// fewer than 4 bits per line can not show letters.
		if ( p.height * res < 3.5 )
		{
			r.problem = "mod.chiselsandbits.retro.text.tooSmall";
			r.problemArgs = new Object[] { String.format( Locale.ROOT, "%.3f", 4.0 / res ) };
			return r;
		}

		final List<String> lines = new ArrayList<String>();
		for ( final String l : p.lines )
		{
			lines.add( l == null ? "" : l );
		}
		while ( !lines.isEmpty() && lines.get( lines.size() - 1 ).trim().isEmpty() )
		{
			lines.remove( lines.size() - 1 );
		}

		if ( lines.isEmpty() )
		{
			r.problem = "mod.chiselsandbits.retro.text.empty";
			return r;
		}

		// size the font so a line ( ascent + descent ) is lineH pixels.
		final int style = ( p.bold ? Font.BOLD : 0 ) | ( p.italic ? Font.ITALIC : 0 );
		final BufferedImage scratch = new BufferedImage( 1, 1, BufferedImage.TYPE_BYTE_GRAY );
		final Graphics2D sg = scratch.createGraphics();
		final Font base = font( p.font, style, 100f );
		final FontMetrics bm = sg.getFontMetrics( base );
		final float size = 100f * lineH / Math.max( 1, bm.getAscent() + bm.getDescent() );
		final Font font = base.deriveFont( size );
		final FontMetrics fm = sg.getFontMetrics( font );
		sg.dispose();

		// letters are placed one by one so the spacing can be changed.
		final java.awt.font.FontRenderContext frc = new java.awt.font.FontRenderContext( null, true, true );
		final int pad = lineH / 4; // italic overhang, negative spacing
		final int lineStep = Math.max( 1, lineH + p.lineSpacing );
		float widest = 1;
		for ( final String l : lines )
		{
			float x = 0;
			for ( final String ch : letters( l ) )
			{
				x += (float) font.getStringBounds( ch, frc ).getWidth() + p.letterSpacing;
			}
			widest = Math.max( widest, x );
		}
		final int width = (int) Math.ceil( widest ) + 2 * pad;
		final int height = lineStep * ( lines.size() - 1 ) + lineH + 2 * pad;
		if ( (long) width * height > 64L * 1024 * 1024 )
		{
			r.problem = "mod.chiselsandbits.retro.text.tooBig";
			return r;
		}

		final BufferedImage img = new BufferedImage( width, height, BufferedImage.TYPE_BYTE_GRAY );
		final Graphics2D g = img.createGraphics();
		g.setRenderingHint( RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON );
		g.setRenderingHint( RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON );
		g.setRenderingHint( RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON );
		g.setFont( font );
		g.setColor( java.awt.Color.WHITE );
		for ( int i = 0; i < lines.size(); ++i )
		{
			float x = pad;
			for ( final String ch : letters( lines.get( i ) ) )
			{
				g.drawString( ch, x, pad + i * lineStep + fm.getAscent() );
				x += (float) font.getStringBounds( ch, frc ).getWidth() + p.letterSpacing;
			}
		}
		g.dispose();

		// tight box around the ink.
		final byte[] px = ( (java.awt.image.DataBufferByte) img.getRaster().getDataBuffer() ).getData();
		int minX = width, maxX = -1, minY = height, maxY = -1;
		for ( int y = 0; y < height; ++y )
		{
			for ( int x = 0; x < width; ++x )
			{
				if ( ( px[y * width + x] & 0xff ) >= 128 )
				{
					minX = Math.min( minX, x );
					maxX = Math.max( maxX, x );
					minY = Math.min( minY, y );
					maxY = Math.max( maxY, y );
				}
			}
		}

		if ( maxX < 0 )
		{
			r.problem = "mod.chiselsandbits.retro.text.empty";
			return r;
		}

		final int mode = p.mode;
		final int depth = Math.max( 1, p.depth );

		// raised: plate behind letters. stencil: a plate with letter holes and a
		// border. engrave: only the letter shape, at the front ( it is removed ).
		final int plate = mode == STENCIL ? Math.max( 1, p.plate > 0 ? p.plate : depth ) : mode == ENGRAVE ? 0 : Math.max( 0, p.plate );
		final int margin = mode == STENCIL ? Math.max( 1, lineH / 8 ) : 0;
		final int inkW = maxX - minX + 1, inkH = maxY - minY + 1;
		final int w = inkW + 2 * margin, h = inkH + 2 * margin;
		final int d = mode == RAISED ? plate + depth : mode == STENCIL ? plate : depth;
		final int engraveMarker = BlockInformationIds.id( new mod.chiselsandbits.blockinformation.BlockInformation( net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), java.util.Optional.empty() ) );

		if ( mode == RAISED && p.material == 0 || mode == STENCIL && p.plateMaterial == 0 )
		{
			r.problem = "mod.chiselsandbits.retro.text.noMaterialSet";
			return r;
		}

		final int sx = ( w + res - 1 ) / res, sy = ( h + res - 1 ) / res, sz = ( d + res - 1 ) / res;
		if ( (long) sx * sy * sz > maxBlocks )
		{
			r.problem = "mod.chiselsandbits.retro.text.tooManyBlocks";
			r.problemArgs = new Object[] { sx * sy * sz, maxBlocks };
			return r;
		}

		final RetroVoxel[] blobs = new RetroVoxel[sx * sy * sz];
		final int zBase = mode == ENGRAVE ? sz * res - d : 0;

		for ( int y = 0; y < h; ++y )
		{
			// image rows go down, blocks go up.
			final int fy = h - 1 - y;
			for ( int x = 0; x < w; ++x )
			{
				final int ix = x - margin, iy = y - margin;
				final boolean ink = ix >= 0 && iy >= 0 && ix < inkW && iy < inkH && ( px[( minY + iy ) * width + minX + ix] & 0xff ) >= 128;
				if ( !ink && plate == 0 )
				{
					continue;
				}

				for ( int z = 0; z < d; ++z )
				{
					final int state;
					if ( mode == ENGRAVE )
					{
						state = engraveMarker;
					}
					else if ( mode == STENCIL )
					{
						state = ink ? 0 : p.plateMaterial;
					}
					else if ( z < plate )
					{
						state = p.plateMaterial;
					}
					else if ( ink )
					{
						state = p.material;
					}
					else
					{
						continue;
					}

					if ( state == 0 )
					{
						continue;
					}

					final int fz = z + zBase;
					final int bi = x / res + sx * ( fy / res + sy * ( fz / res ) );
					RetroVoxel b = blobs[bi];
					if ( b == null )
					{
						b = blobs[bi] = new RetroVoxel();
					}

					b.set( s, x % res, fy % res, fz % res, state );
					r.bits++;
				}
			}
		}

		final byte[][] bytes = new byte[blobs.length][];
		for ( int i = 0; i < blobs.length; ++i )
		{
			if ( blobs[i] == null )
			{
				continue;
			}

			blobs[i].normalize();
			if ( blobs[i].isEmpty() )
			{
				continue;
			}
			r.maxFineCells = Math.max( r.maxFineCells, blobs[i].getFineCellCount() );
			bytes[i] = blobs[i].toBytes();
			r.maxBlockBytes = Math.max( r.maxBlockBytes, bytes[i].length );
		}

		if ( r.maxFineCells > maxFineCells )
		{
			r.problem = "mod.chiselsandbits.retro.text.tooDetailed";
			r.problemArgs = new Object[] { r.maxFineCells, maxFineCells };
		}
		else if ( r.maxBlockBytes > TextTemplate.MAX_BLOCK_BYTES )
		{
			r.problem = "mod.chiselsandbits.retro.text.tooDetailed";
			r.problemArgs = new Object[] { r.maxBlockBytes / 1024 + " KB", TextTemplate.MAX_BLOCK_BYTES / 1024 + " KB" };
		}

		r.template = new TextTemplate( sx, sy, sz, s, p.label(), mode == ENGRAVE, bytes );
		r.data = r.template.toBytes();
		if ( r.problem == null && r.data.length > TextTemplate.MAX_TOTAL_BYTES )
		{
			r.problem = "mod.chiselsandbits.retro.text.tooBig";
		}

		return r;
	}

}
