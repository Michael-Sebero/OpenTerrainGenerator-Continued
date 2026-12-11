package com.pg85.otg.forge.gui;

import java.io.IOException;
import java.util.Map.Entry;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.lwjgl.input.Keyboard;

import com.pg85.otg.configuration.dimensions.DimensionConfigGui;
import com.pg85.otg.forge.gui.dimensions.OTGGuiDimensionList;
import com.pg85.otg.forge.gui.presets.OTGGuiPresetList;

@SideOnly(Side.CLIENT)
public class OTGGuiEnterWorldName extends GuiScreen
{	
    private GuiScreen sender;
    private GuiTextField newWorldNameTextField;
    private GuiButton btnOk;
    private String worldName;
    private boolean bExists = false;
    private boolean bIsIllegal = false;
    
    public OTGGuiEnterWorldName(GuiScreen sender, String originalValue)
    {
        this.sender = sender;
        worldName = originalValue;
    }
        
    @Override
    public boolean doesGuiPauseGame()
    {
        return false;
    }
    
    public void onGuiClosed()
    {
        Keyboard.enableRepeatEvents(false);
    }

    public void updateScreen()
    {
        this.newWorldNameTextField.updateCursorCounter();
    }
    
    // Init / drawing
        
    String worldNameRegex = "^[\\(\\)a-zA-Z0-9 _-]+$";
    public void initGui()
    {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();
        btnOk = new GuiButton(0, this.width / 2 - 102, 87, 100, 20, I18n.format("Ok", new Object[0]));
    	btnOk.enabled = false;
        this.buttonList.add(btnOk);
        this.buttonList.add(new GuiButton(1, this.width / 2 + 2, 87, 100, 20, I18n.format("gui.cancel", new Object[0])));
        this.newWorldNameTextField = new GuiTextField(2, this.fontRenderer, this.width / 2 - 100, 60, 200, 20);
        this.newWorldNameTextField.setFocused(true);
        this.newWorldNameTextField.setText(worldName != null ? worldName : "");
        
        bIsIllegal = false;
        if(worldName.toLowerCase().equals("overworld") || !worldName.matches(worldNameRegex))
        {
        	bIsIllegal = true;
        }
        
        bExists = false;
        if(sender instanceof OTGGuiDimensionList)
        {
        	bExists = this.mc.getSaveLoader().getWorldInfo(worldName) != null;
        } 
        else if(sender instanceof OTGGuiPresetList)
        {
            for(Entry<String, DimensionConfigGui> world : GuiHandler.GuiPresets.entrySet())
            {
            	if(world.getKey().toLowerCase().trim().equals(this.worldName.toLowerCase().trim()))
            	{
            		bExists = true;
            		break;            		
            	}
            }
        }
                
        if(bIsIllegal || bExists || worldName.trim().isEmpty())
        {
        	btnOk.enabled = false;
        } else {	        	
        	btnOk.enabled = true;
        }
    }
    
    public void drawScreen(int p_73863_1_, int p_73863_2_, float p_73863_3_)
    {
        this.drawDefaultBackground();
        boolean namingWorld = sender instanceof OTGGuiDimensionList;
        this.drawCenteredString(this.fontRenderer, namingWorld ? "Name your new world" : "Name the new preset", this.width / 2, 20, 16777215);
        this.drawString(this.fontRenderer, namingWorld ? I18n.format("selectWorld.enterName") : "Preset name", this.width / 2 - 100, 47, 10526880);
        this.newWorldNameTextField.drawTextBox();
        
        String problem = null;
        if(this.worldName.trim().isEmpty())
        {
        	problem = "Type a name.";
        }
        else if(bIsIllegal)
        {
        	problem = "Use only letters, numbers, spaces, -, _ and brackets, and not \"overworld\".";
        }
        else if(bExists)
        {
        	problem = (namingWorld ? "A world" : "A preset") + " with this name already exists.";
        }
        if(problem != null)
        {
        	this.drawCenteredString(this.fontRenderer, problem, this.width / 2, 115, 0xFF5555);
        }
        
        super.drawScreen(p_73863_1_, p_73863_2_, p_73863_3_);
    }
    
    // Mouse / keyboard
        
    protected void actionPerformed(GuiButton button)
    {
        if (button.enabled)
        {
        	if(sender instanceof OTGGuiDimensionList)
        	{
        		((OTGGuiDimensionList)sender).worldName = this.worldName;
        	}
        	else if(sender instanceof OTGGuiPresetList)
        	{
        		((OTGGuiPresetList)sender).newPresetName = this.worldName;
        	}
        	sender.confirmClicked(button == btnOk, 0);
        	// Creating the world leaves this screen; only go back if it didn't.
        	if(this.mc.currentScreen == this)
        	{
        		this.mc.displayGuiScreen(sender);
        	}
        }
    }

    protected void keyTyped(char p_73869_1_, int p_73869_2_)
    {
        if (p_73869_2_ == 1) // Escape
        {
        	this.actionPerformed((GuiButton)this.buttonList.get(1));
        	return;
        }
        this.newWorldNameTextField.textboxKeyTyped(p_73869_1_, p_73869_2_);
        ((GuiButton)this.buttonList.get(0)).enabled = this.newWorldNameTextField.getText().trim().length() > 0;

        if (p_73869_2_ == 28 || p_73869_2_ == 156)
        {
            this.actionPerformed((GuiButton)this.buttonList.get(0));
        }
        
        this.worldName = this.newWorldNameTextField.getText().trim();	        	     
        	        
        bIsIllegal = false;
        if(worldName.toLowerCase().equals("overworld") || !worldName.matches(worldNameRegex))
        {
        	bIsIllegal = true;
        }
        
        bExists = false;
        if(sender instanceof OTGGuiDimensionList)
        {
        	bExists = this.mc.getSaveLoader().getWorldInfo(worldName) != null;
        } 
        else if(sender instanceof OTGGuiPresetList)
        {
            for(Entry<String, DimensionConfigGui> world : GuiHandler.GuiPresets.entrySet())
            {
            	if(world.getKey().toLowerCase().trim().equals(this.worldName.toLowerCase().trim()))
            	{
            		bExists = GuiHandler.GuiPresets.containsKey(this.worldName.trim());
            		break;            		
            	}
            }
        }
        
        if(bIsIllegal || bExists || this.worldName.trim().isEmpty())
        {
        	btnOk.enabled = false;
        } else {	        	
        	btnOk.enabled = true;
        }
    }

    protected void mouseClicked(int p_73864_1_, int p_73864_2_, int p_73864_3_) throws IOException
    {
        super.mouseClicked(p_73864_1_, p_73864_2_, p_73864_3_);
        this.newWorldNameTextField.mouseClicked(p_73864_1_, p_73864_2_, p_73864_3_);
    }    
}
